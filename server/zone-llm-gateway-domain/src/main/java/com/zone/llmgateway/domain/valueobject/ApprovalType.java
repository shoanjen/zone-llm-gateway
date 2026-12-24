package com.zone.llmgateway.domain.valueobject;

/**
 * 申请类型（批 3b）：接入（签发新密钥）/ 提额（配额或预算上调）。续期、模型准入非本批。
 */
public enum ApprovalType {

    /** 接入申请：为指定项目签发一把新密钥（批准后领取即签发） */
    KEY_ISSUE,

    /** 提额申请：上调项目月配额/日配额/预算上限 */
    QUOTA_INCREASE
}
