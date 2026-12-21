package com.zone.llmgateway.infrastructure.identity;

import com.alibaba.fastjson2.JSONArray;
import com.alibaba.fastjson2.JSONObject;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 企业微信适配器（research D1；实现以官方文档为准）：corpid+corpsecret → access_token →
 * department/list 全量 + user/list 按部门（含手机号邮箱需性能敏感接口时换 user/get）。
 * OAuth：oauth2/authorize → code → auth/getuserinfo 得 userid → user/get 补详情。
 */
@Component
public class WecomDirectoryClient extends AbstractDirectoryClient {

    public WecomDirectoryClient(IdentitySourceCredentialReader credentialReader) {
        super(credentialReader);
    }

    @Override
    public String source() {
        return "WECOM";
    }

    @Override
    public String authorizeUrl(String state) {
        Map<String, String> conf = config();
        String corpId = configOr(conf, "corpId").isBlank() ? configOr(conf, "appKey") : configOr(conf, "corpId");
        String redir = configOr(conf, "redirectUri");
        if (corpId.isBlank() || redir.isBlank()) {
            return null;
        }
        return "https://login.work.weixin.qq.com/wwlogin/sso/login?login_type=CorpApp&appid=" + enc(corpId)
                + "&agentid=" + enc(configOr(conf, "agentId")) + "&redirect_uri=" + enc(redir) + "&state=" + enc(state);
    }

    @Override
    public ExternalIdentity exchangeIdentity(String code, String redirectUri) {
        Map<String, String> conf = config();
        String token = accessToken();
        JSONObject userInfo = DirectoryRestClient.get(
                "https://qyapi.weixin.qq.com/cgi-bin/auth/getuserinfo?access_token=" + token + "&code=" + code,
                Map.of());
        if (userInfo.getIntValue("errcode") != 0) {
            throw new IllegalStateException("企微 getuserinfo 失败: " + userInfo.getString("errmsg"));
        }
        String userid = userInfo.getString("userid");
        JSONObject detail = DirectoryRestClient.get(
                "https://qyapi.weixin.qq.com/cgi-bin/user/get?access_token=" + token + "&userid=" + userid,
                Map.of());
        return new ExternalIdentity(userid, detail.getString("unionid"),
                detail.getString("mobile"), detail.getString("email"), detail.getString("name"));
    }

    @Override
    public List<DirectoryDept> listDepartments() {
        JSONObject resp = DirectoryRestClient.get(
                "https://qyapi.weixin.qq.com/cgi-bin/department/list?access_token=" + accessToken(),
                Map.of());
        if (resp.getIntValue("errcode") != 0) {
            throw new IllegalStateException("企微部门列表失败: " + resp.getString("errmsg"));
        }
        JSONArray departments = resp.getJSONArray("department");
        List<DirectoryDept> out = new ArrayList<>();
        if (departments != null) {
            for (int i = 0; i < departments.size(); i++) {
                JSONObject d = departments.getJSONObject(i);
                out.add(new DirectoryDept(String.valueOf(d.getLongValue("id")), d.getString("name"),
                        String.valueOf(d.getLongValue("parentid"))));
            }
        }
        return out;
    }

    @Override
    protected List<DirectoryUser> listUsersOf(String deptExternalId) {
        JSONObject resp = DirectoryRestClient.get(
                "https://qyapi.weixin.qq.com/cgi-bin/user/list?access_token=" + accessToken()
                        + "&department_id=" + deptExternalId + "&fetch_child=0",
                Map.of());
        if (resp.getIntValue("errcode") != 0) {
            throw new IllegalStateException("企微成员列表失败: " + resp.getString("errmsg"));
        }
        JSONArray users = resp.getJSONArray("userlist");
        List<DirectoryUser> out = new ArrayList<>();
        if (users != null) {
            for (int i = 0; i < users.size(); i++) {
                JSONObject u = users.getJSONObject(i);
                out.add(new DirectoryUser(u.getString("userid"), u.getString("unionid"),
                        u.getString("mobile"), u.getString("email"), u.getString("name"),
                        List.of(deptExternalId)));
            }
        }
        return out;
    }

    private String accessToken() {
        Map<String, String> conf = config();
        return cachedToken("WECOM", () -> {
            JSONObject resp = DirectoryRestClient.get(
                    "https://qyapi.weixin.qq.com/cgi-bin/gettoken?corpid=" + configOr(conf, "corpId")
                            + "&corpsecret=" + configOr(conf, "appSecret"),
                    Map.of());
            return resp.getString("access_token");
        });
    }
}
