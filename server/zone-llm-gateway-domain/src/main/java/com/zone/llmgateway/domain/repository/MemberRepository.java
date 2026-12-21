package com.zone.llmgateway.domain.repository;

import com.zone.llmgateway.domain.entity.Member;

import java.time.LocalDateTime;
import java.util.List;

/**
 * 成员名册仓储。
 */
public interface MemberRepository {

    /**
     * 分页查询（keyword 模糊命中 username/name/phone/email；size 钳制由实现执行）。
     *
     * @param q 分页参数
     * @return 分页结果
     */
    PageResult<Member> page(PageQuery q);

    /**
     * 按用户名查成员；不存在返回 null。
     *
     * @param username 登录账号
     * @return 成员或 null
     */
    Member findByUsername(String username);

    /**
     * 按手机号或邮箱查成员（合并识别；命中集合可能为空，多条即冲突由调用方裁决）。
     *
     * @param phone 手机号（可空）
     * @param email 邮箱（可空）
     * @return 命中成员列表
     */
    List<Member> findByPhoneOrEmail(String phone, String email);

    /**
     * 按 id 查成员；不存在返回 null。
     *
     * @param id 成员 id
     * @return 成员或 null
     */
    Member findById(long id);

    /**
     * 新增成员并回写自增 id。
     *
     * @param member 成员实体
     */
    void save(Member member);

    /**
     * 更新成员（姓名/手机号/邮箱/角色/状态等）。
     *
     * @param member 成员实体（须带 id）
     */
    void update(Member member);

    /**
     * 启用中的平台管理员数量（最后管理员守卫）。
     *
     * @return 数量
     */
    long countEnabledPlatformAdmins();

    /**
     * 成员总数（初始化向导/首管理员引导的零成员判定）。
     *
     * @return 数量
     */
    long count();

    /**
     * 更新最近登录时间。
     *
     * @param id 成员 id
     * @param at 登录时间
     */
    void recordLogin(long id, LocalDateTime at);

    /**
     * 按 id 批量查成员（密钥页归属名拼装）。
     *
     * @param ids 成员 id 集合
     * @return 命中成员列表
     */
    List<Member> findByIds(List<Long> ids);
}
