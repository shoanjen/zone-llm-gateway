package com.zone.llmgateway.infrastructure.persistence;

import com.zone.llmgateway.domain.entity.ApiKey;
import com.zone.llmgateway.domain.entity.App;
import com.zone.llmgateway.domain.entity.Team;
import com.zone.llmgateway.domain.entity.UsageStatDay;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwApiKeyDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwAppDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwTeamDO;
import com.zone.llmgateway.infrastructure.persistence.dataobject.GwUsageStatDayDO;
import com.zone.llmgateway.infrastructure.persistence.translator.GwApiKeyTranslator;
import com.zone.llmgateway.infrastructure.persistence.translator.GwAppTranslator;
import com.zone.llmgateway.infrastructure.persistence.translator.GwTeamTranslator;
import com.zone.llmgateway.infrastructure.persistence.translator.GwUsageStatDayTranslator;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 批 3a V4 新列的 DO↔实体往返（data-model §1–§3）：归因列、密钥限额列、预算列零丢失。
 */
class GwUsageGovernanceColumnsTranslatorTest {

    @Test
    void usageStatDayCarriesAttributionColumns() {
        UsageStatDay e = new UsageStatDay();
        e.setKeyId(41L);
        e.setOwnerMemberId(7L);
        GwUsageStatDayDO d = GwUsageStatDayTranslator.toDo(e);
        assertThat(d.getKeyId()).isEqualTo(41L);
        assertThat(d.getOwnerMemberId()).isEqualTo(7L);
        UsageStatDay back = GwUsageStatDayTranslator.toEntity(d);
        assertThat(back.getKeyId()).isEqualTo(41L);
        assertThat(back.getOwnerMemberId()).isEqualTo(7L);
    }

    @Test
    void apiKeyCarriesLimitColumns() {
        ApiKey e = new ApiKey();
        e.setQpmLimit(10);
        e.setConcurrencyLimit(2);
        e.setDailyTokenQuota(500000L);
        GwApiKeyDO d = GwApiKeyTranslator.toDo(e);
        assertThat(d.getQpmLimit()).isEqualTo(10);
        assertThat(d.getConcurrencyLimit()).isEqualTo(2);
        assertThat(d.getDailyTokenQuota()).isEqualTo(500000L);
        ApiKey back = GwApiKeyTranslator.toEntity(d);
        assertThat(back.getQpmLimit()).isEqualTo(10);
        assertThat(back.getConcurrencyLimit()).isEqualTo(2);
        assertThat(back.getDailyTokenQuota()).isEqualTo(500000L);
    }

    @Test
    void appCarriesBudgetColumns() {
        App e = new App();
        e.setBudgetLimit(new BigDecimal("100.00"));
        e.setBudgetAlertPct(80);
        e.setBudgetHardStop(1);
        GwAppDO d = GwAppTranslator.toDo(e);
        assertThat(d.getBudgetLimit()).isEqualByComparingTo("100.00");
        assertThat(d.getBudgetAlertPct()).isEqualTo(80);
        assertThat(d.getBudgetHardStop()).isEqualTo(1);
        App back = GwAppTranslator.toEntity(d);
        assertThat(back.getBudgetLimit()).isEqualByComparingTo("100.00");
        assertThat(back.getBudgetAlertPct()).isEqualTo(80);
        assertThat(back.isBudgetHardStop()).isTrue();
    }

    @Test
    void teamCarriesBudgetColumns() {
        Team e = new Team();
        e.setBudgetLimit(new BigDecimal("900.00"));
        e.setBudgetAlertPct(90);
        e.setBudgetHardStop(0);
        GwTeamDO d = GwTeamTranslator.toDo(e);
        assertThat(d.getBudgetLimit()).isEqualByComparingTo("900.00");
        assertThat(d.getBudgetAlertPct()).isEqualTo(90);
        assertThat(d.getBudgetHardStop()).isZero();
        Team back = GwTeamTranslator.toEntity(d);
        assertThat(back.getBudgetLimit()).isEqualByComparingTo("900.00");
        assertThat(back.getBudgetAlertPct()).isEqualTo(90);
        assertThat(back.isBudgetHardStop()).isFalse();
    }
}
