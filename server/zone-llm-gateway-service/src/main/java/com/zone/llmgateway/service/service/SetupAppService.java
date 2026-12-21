package com.zone.llmgateway.service.service;

import com.zone.llmgateway.domain.valueobject.AdminSession;
import com.zone.llmgateway.service.request.SetupAdminReq;
import com.zone.llmgateway.service.request.SetupIdentitySourceReq;
import com.zone.llmgateway.service.response.IdentitySourceRes;
import com.zone.llmgateway.service.response.LoginRes;
import com.zone.llmgateway.service.response.SetupStatusRes;

/**
 * 初始化向导用例契约（US4）：仅"成员表为空"窗口开放，第一名成员产生后自动关闭（BIZ-7007，
 * research D11——批 1 评审否决"未登录可调用的初始化接口"的结构化解法）。
 */
public interface SetupAppService {

    /**
     * 初始化状态（前端首屏判定是否进向导）。
     *
     * @return 状态
     */
    SetupStatusRes status();

    /**
     * 向导第一步：创建第一个超级管理员（平台管理员 + 默认团队 + 并入团队）并签发会话。
     *
     * @param req 管理员基线
     * @return 登录出参（token 一次性）
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 窗口已关闭（BIZ-7007）或参数不合法（BIZ-4001）
     */
    LoginRes admin(SetupAdminReq req);

    /**
     * 向导第二步（可选）：配置并启用一个外部身份源。窗口 = 零成员 或 持启用中平台管理员会话
     * （第一步已建号并签发 token——第二步天然携带，research D11 守卫粒度依向导两步流修正）。
     *
     * @param req      身份源配置
     * @param operator 操作者会话（web 层自 Zone-Auth-Token 解析；可空=纯零成员窗口）
     * @return 保存后的配置
     * @throws com.zone.middleware.common.exception.ZoneBusinessException 窗口已关闭（BIZ-7007）或连通失败（BIZ-7004）
     */
    IdentitySourceRes identitySource(SetupIdentitySourceReq req, AdminSession operator);
}
