package com.zone.llmgateway.infrastructure.identity;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 钉钉适配器（research D1；实现以官方文档为准）：app_key/secret → app_token（v1/gettoken）→
 * contact/v1 部门/成员分页；扫码登录 authCode → /v1.0/oauth2/userAccessToken → users/me。
 */
@Component
public class DingtalkDirectoryClient extends AbstractDirectoryClient {

    public DingtalkDirectoryClient(IdentitySourceCredentialReader credentialReader) {
        super(credentialReader);
    }

    @Override
    public String source() {
        return "DINGTALK";
    }

    @Override
    public String authorizeUrl(String state) {
        Map<String, String> conf = config();
        String appKey = configOr(conf, "appKey");
        String redir = configOr(conf, "redirectUri");
        if (appKey.isBlank() || redir.isBlank()) {
            return null;
        }
        return "https://login.dingtalk.com/oauth2/auth?redirect_uri=" + enc(redir)
                + "&response_type=code&client_id=" + enc(appKey) + "&scope=openid&state=" + enc(state)
                + "&prompt=consent";
    }

    @Override
    public ExternalIdentity exchangeIdentity(String code, String redirectUri) {
        Map<String, String> conf = config();
        JSONObject tokenResp = DirectoryRestClient.post(
                "https://api.dingtalk.com/v1.0/oauth2/userAccessToken",
                JSON.toJSONString(Map.of(
                        "clientId", configOr(conf, "appKey"),
                        "clientSecret", configOr(conf, "appSecret"),
                        "code", code,
                        "grantType", "authorization_code")));
        String accessToken = tokenResp.getJSONObject("result") == null ? null
                : tokenResp.getJSONObject("result").getString("accessToken");
        if (accessToken == null) {
            throw new IllegalStateException("钉钉 authCode 换 token 失败");
        }
        JSONObject me = DirectoryRestClient.get("https://api.dingtalk.com/v1.0/contact/users/me",
                Map.of("x-acs-dingtalk-access-token", accessToken));
        String unionId = me.getString("unionId");
        String mobile = me.getString("mobile");
        return new ExternalIdentity(unionId, unionId, mobile, null, me.getString("nick"));
    }

    @Override
    public List<DirectoryDept> listDepartments() {
        String token = appAccessToken();
        List<DirectoryDept> out = new ArrayList<>();
        long cursor = 0;
        boolean hasMore = true;
        while (hasMore) {
            JSONObject resp = DirectoryRestClient.get(
                    "https://oapi.dingtalk.com/topapi/v2/department/listsub?access_token=" + token
                            + "&dept_id=1",
                    Map.of());
            JSONObject result = resp.getJSONObject("result");
            if (result == null) {
                throw new IllegalStateException("钉钉部门列表失败: " + resp.getString("errmsg"));
            }
            JSONArray items = result.getJSONArray("result");
            if (items != null) {
                for (int i = 0; i < items.size(); i++) {
                    JSONObject d = items.getJSONObject(i);
                    out.add(new DirectoryDept(String.valueOf(d.getLongValue("dept_id")), d.getString("name"),
                            String.valueOf(d.getLongValue("parent_id"))));
                }
            }
            hasMore = false; // listsub 一次返回直属子部门；全量由 DirectorySyncService 递归展开（借 parentExternalId）
        }
        return out;
    }

    @Override
    protected List<DirectoryUser> listUsersOf(String deptExternalId) {
        String token = appAccessToken();
        JSONObject body = new JSONObject();
        body.put("dept_id", Long.parseLong(deptExternalId));
        body.put("cursor", 0L);
        body.put("size", 100);
        JSONObject resp = DirectoryRestClient.post(
                "https://oapi.dingtalk.com/topapi/v2/user/list?access_token=" + token,
                body.toJSONString());
        JSONObject result = resp.getJSONObject("result");
        if (result == null) {
            throw new IllegalStateException("钉钉成员列表失败: " + resp.getString("errmsg"));
        }
        JSONArray users = result.getJSONArray("list");
        List<DirectoryUser> out = new ArrayList<>();
        if (users != null) {
            for (int i = 0; i < users.size(); i++) {
                JSONObject u = users.getJSONObject(i);
                out.add(new DirectoryUser(u.getString("userid"), u.getString("unionid"),
                        u.getString("mobile"), null, u.getString("name"),
                        List.of(deptExternalId)));
            }
        }
        return out;
    }

    private String appAccessToken() {
        Map<String, String> conf = config();
        return cachedToken("DINGTALK", () -> {
            JSONObject resp = DirectoryRestClient.get(
                    "https://oapi.dingtalk.com/gettoken?appkey=" + configOr(conf, "appKey")
                            + "&appsecret=" + configOr(conf, "appSecret"),
                    Map.of());
            return resp.getString("access_token");
        });
    }
}
