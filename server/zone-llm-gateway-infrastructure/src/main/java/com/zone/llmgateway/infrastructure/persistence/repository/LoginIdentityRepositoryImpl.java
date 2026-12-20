package com.zone.llmgateway.infrastructure.persistence.repository;

import com.baomidou.mybatisplus.core.conditions.query.LambdaQueryWrapper;
import com.zone.llmgateway.domain.entity.LoginIdentity;
import com.zone.llmgateway.domain.repository.LoginIdentityRepository;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwLoginIdentityDO;
import com.zone.llmgateway.infrastructure.persistence.mapper.GwLoginIdentityMapper;
import com.zone.llmgateway.infrastructure.persistence.translator.GwLoginIdentityTranslator;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.util.List;

@Service
@RequiredArgsConstructor
public class LoginIdentityRepositoryImpl implements LoginIdentityRepository {

    private final GwLoginIdentityMapper mapper;

    @Override
    public LoginIdentity findByExternal(String source, String externalId) {
        return GwLoginIdentityTranslator.toEntity(mapper.selectOne(new LambdaQueryWrapper<GwLoginIdentityDO>()
                .eq(GwLoginIdentityDO::getSource, source)
                .eq(GwLoginIdentityDO::getExternalId, externalId)));
    }

    @Override
    public List<LoginIdentity> listByMember(long memberId) {
        return mapper.selectList(new LambdaQueryWrapper<GwLoginIdentityDO>()
                .eq(GwLoginIdentityDO::getMemberId, memberId).orderByAsc(GwLoginIdentityDO::getId))
                .stream().map(GwLoginIdentityTranslator::toEntity).toList();
    }

    @Override
    public List<LoginIdentity> listBySource(String source) {
        return mapper.selectList(new LambdaQueryWrapper<GwLoginIdentityDO>()
                .eq(GwLoginIdentityDO::getSource, source))
                .stream().map(GwLoginIdentityTranslator::toEntity).toList();
    }

    @Override
    public void save(LoginIdentity identity) {
        GwLoginIdentityDO row = GwLoginIdentityTranslator.toDo(identity);
        mapper.insert(row);
        identity.setId(row.getId());
    }

    @Override
    public void deleteById(long id) {
        mapper.deleteById(id);
    }
}
