package com.zone.llmgateway.infrastructure.identity;

import com.alibaba.fastjson2.JSON;
import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 飞书开放平台适配器（research D1 端点对照；实现以官方文档为准）：
 * app_access_token(internal) → contact/v3 部门树+按部门成员 → OAuth v2 code 换 token → user_info。
 */
@Component
public class FeishuDirectoryClient extends AbstractDirectoryClient {

    public FeishuDirectoryClient(IdentitySourceCredentialReader credentialReader) {
        super(credentialReader);
    }

    @Override
    public String source() {
        return "FEISHU";
    }

    @Override
    public String authorizeUrl(String state) {
        Map<String, String> conf = config();
        String appKey = configOr(conf, "appKey");
        String redir = configOr(conf, "redirectUri");
        if (appKey.isBlank() || redir.isBlank()) {
            return null;
        }
        return "https://open.feishu.cn/open-apis/authen/v1/authorize?app_id=" + enc(appKey)
                + "&redirect_uri=" + enc(redir) + "&state=" + enc(state);
    }

    @Override
    public ExternalIdentity exchangeIdentity(String code, String redirectUri) {
        Map<String, String> conf = config();
        JSONObject tokenResp = DirectoryRestClient.post(
                "https://open.feishu.cn/open-apis/authen/v2/oauth/token",
                JSON.toJSONString(Map.of(
                        "grant_type", "authorization_code",
                        "client_id", configOr(conf, "appKey"),
                        "client_secret", configOr(conf, "appSecret"),
                        "code", code,
                        "redirect_uri", redirectUri == null || redirectUri.isBlank()
                                ? configOr(conf, "redirectUri") : redirectUri)));
        String accessToken = tokenResp.getString("access_token");
        if (accessToken == null) {
            throw new IllegalStateException("飞书 code 换 token 失败: " + tokenResp.getString("msg"));
        }
        JSONObject userInfo = DirectoryRestClient.get(
                "https://open.feishu.cn/open-apis/authen/v1/user_info",
                Map.of("Authorization", "Bearer " + accessToken));
        JSONObject data = userInfo.getJSONObject("data") == null ? new JSONObject() : userInfo.getJSONObject("data");
        return new ExternalIdentity(data.getString("open_id"), data.getString("union_id"),
                data.getString("mobile"), data.getString("email"), data.getString("name"));
    }

    @Override
    public List<DirectoryDept> listDepartments() {
        String token = appAccessToken();
        List<DirectoryDept> out = new ArrayList<>();
        String pageToken = "";
        while (true) {
            JSONObject resp = DirectoryRestClient.get(
                    "https://open.feishu.cn/open-apis/contact/v3/departments?department_id_type=department_id"
                            + "&fetch_child=true&parent_department_id=0&page_size=50"
                            + (pageToken.isEmpty() ? "" : "&page_token=" + pageToken),
                    Map.of("Authorization", "Bearer " + token));
            JSONObject data = resp.getJSONObject("data");
            JSONArray items = data == null ? null : data.getJSONArray("items");
            if (items != null) {
                for (int i = 0; i < items.size(); i++) {
                    JSONObject d = items.getJSONObject(i);
                    out.add(new DirectoryDept(d.getString("department_id"), d.getString("name"),
                            d.getString("parent_department_id")));
                }
            }
            pageToken = data == null || data.getString("page_token") == null ? "" : data.getString("page_token");
            if (!"true".equals(String.valueOf(data == null ? null : data.getBoolean("has_more")))) {
                break;
            }
        }
        return out;
    }

    @Override
    protected List<DirectoryUser> listUsersOf(String deptExternalId) {
        String token = appAccessToken();
        List<DirectoryUser> out = new ArrayList<>();
        String pageToken = "";
        while (true) {
            JSONObject resp = DirectoryRestClient.get(
                    "https://open.feishu.cn/open-apis/contact/v3/users/find_by_department?department_id="
                            + deptExternalId + "&page_size=50" + (pageToken.isEmpty() ? "" : "&page_token=" + pageToken),
                    Map.of("Authorization", "Bearer " + token));
            JSONObject data = resp.getJSONObject("data");
            JSONArray items = data == null ? null : data.getJSONArray("items");
            if (items != null) {
                for (int i = 0; i < items.size(); i++) {
                    JSONObject u = items.getJSONObject(i);
                    out.add(new DirectoryUser(u.getString("user_id"), u.getString("union_id"),
                            u.getString("mobile"), u.getString("email"), u.getString("name"),
                            stringList(u.getJSONArray("department_ids"))));
                }
            }
            pageToken = data == null || data.getString("page_token") == null ? "" : data.getString("page_token");
            if (!"true".equals(String.valueOf(data == null ? null : data.getBoolean("has_more")))) {
                break;
            }
        }
        return out;
    }

    private String appAccessToken() {
        Map<String, String> conf = config();
        return cachedToken("FEISHU", () -> {
            JSONObject resp = DirectoryRestClient.post(
                    "https://open.feishu.cn/open-apis/auth/v3/app_access_token/internal",
                    JSON.toJSONString(Map.of("app_id", configOr(conf, "appKey"),
                            "app_secret", configOr(conf, "appSecret"))));
            return resp.getString("app_access_token");
        });
    }

    private static List<String> stringList(JSONArray arr) {
        List<String> out = new ArrayList<>();
        if (arr != null) {
            for (int i = 0; i < arr.size(); i++) {
                out.add(arr.getString(i));
            }
        }
        return out;
    }
}
