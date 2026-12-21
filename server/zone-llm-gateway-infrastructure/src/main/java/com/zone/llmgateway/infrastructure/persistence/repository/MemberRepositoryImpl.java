package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.baomidou.mybatisplus.extension.plugins.pagination.Page;
import com.zone.llmgateway.domain.entity.Member;
import com.zone.llmgateway.domain.repository.PageQuery;
import com.zone.llmgateway.domain.repository.PageResult;
import com.zone.llmgateway.domain.repository.MemberRepository;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwMemberDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwMemberMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwMemberTranslator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.time.LocalDateTime;
import java.util.List;

@Service
@RequiredArgsConstructor
public class MemberRepositoryImpl implements MemberRepository {

    private final GwMemberMapper mapper;

    @Override
    public PageResult<Member> page(PageQuery q) {
        String kw = q.keyword() == null ? "" : q.keyword().trim();
        LambdaQueryWrapper<GwMemberDO> qw = new LambdaQueryWrapper<GwMemberDO>()
                .and(!kw.isEmpty(), w -> w.like(GwMemberDO::getUsername, kw)
                        .or().like(GwMemberDO::getName, kw)
                        .or().like(GwMemberDO::getPhone, kw)
                        .or().like(GwMemberDO::getEmail, kw))
                .orderByAsc(GwMemberDO::getId);
        Page<GwMemberDO> p = mapper.selectPage(new Page<>(q.page(), Math.min(q.size(), TeamRepositoryImpl.PAGE_SIZE_CLAMP)), qw);
        return new PageResult<>(p.getRecords().stream().map(GwMemberTranslator::toEntity).toList(), p.getTotal());
    }

    @Override
    public Member findByUsername(String username) {
        return GwMemberTranslator.toEntity(mapper.selectOne(new LambdaQueryWrapper<GwMemberDO>()
                .eq(GwMemberDO::getUsername, username)));
    }

    @Override
    public List<Member> findByPhoneOrEmail(String phone, String email) {
        boolean hasPhone = phone != null && !phone.isBlank();
        boolean hasEmail = email != null && !email.isBlank();
        if (!hasPhone && !hasEmail) {
            return List.of();
        }
        return mapper.selectList(new LambdaQueryWrapper<GwMemberDO>()
                        .or(hasPhone, w -> w.eq(GwMemberDO::getPhone, phone))
                        .or(hasEmail, w -> w.eq(GwMemberDO::getEmail, email)))
                .stream().map(GwMemberTranslator::toEntity).toList();
    }

    @Override
    public Member findById(long id) {
        return GwMemberTranslator.toEntity(mapper.selectById(id));
    }

    @Override
    public void save(Member member) {
        GwMemberDO row = GwMemberTranslator.toDo(member);
        mapper.insert(row);
        member.setId(row.getId());
    }

    @Override
    public void update(Member member) {
        mapper.updateById(GwMemberTranslator.toDo(member));
    }

    @Override
    public long countEnabledPlatformAdmins() {
        return mapper.selectCount(new LambdaQueryWrapper<GwMemberDO>()
                .eq(GwMemberDO::getGlobalRole, Member.ROLE_PLATFORM_ADMIN)
                .eq(GwMemberDO::getStatus, 1));
    }

    @Override
    public long count() {
        return mapper.selectCount(null);
    }

    @Override
    public void recordLogin(long id, LocalDateTime at) {
        GwMemberDO patch = new GwMemberDO();
        patch.setId(id);
        patch.setLastLoginAt(at);
        mapper.updateById(patch);
    }

    @Override
    public List<Member> findByIds(List<Long> ids) {
        if (ids == null || ids.isEmpty()) {
            return List.of();
        }
        return mapper.selectBatchIds(ids).stream().map(GwMemberTranslator::toEntity).toList();
    }
}
