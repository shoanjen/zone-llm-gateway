package com.zone.llmgateway.domain.entity;

import com.zone.llmgateway.domain.valueobject.BudgetState;
import org.junit.jupiter.api.Test;

import java.math.BigDecimal;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * 批 3a US3 预算三态谓词（data-model §3/§4）：正常/触阈/超支边界与硬停判定。
 */
class BudgetStateTest {

    private App app(String limit, Integer pct, Integer stop) {
        App a = new App();
        a.setId(1L);
        a.setAppCode("t");
        a.setStatus(1);
        if (limit != null) a.setBudgetLimit(new BigDecimal(limit));
        a.setBudgetAlertPct(pct);
        a.setBudgetHardStop(stop);
        return a;
    }

    @Test
    void noBudget_isNone() {
        assertEquals(BudgetState.NONE, app(null, 80, 0).budgetStateOf(new BigDecimal("999")));
    }

    @Test
    void boundaries_normalWatchOver() {
        App a = app("100.00", 80, 0);
        assertEquals(BudgetState.NORMAL, a.budgetStateOf(new BigDecimal("79.99")));
        assertEquals(BudgetState.WATCH, a.budgetStateOf(new BigDecimal("80.00")), "达阈值即触阈");
        assertEquals(BudgetState.WATCH, a.budgetStateOf(new BigDecimal("100.00")), "=100% 仍触阈（超支按 >）");
        assertEquals(BudgetState.OVER, a.budgetStateOf(new BigDecimal("100.01")));
    }

    @Test
    void customAlertPct_isHonored() {
        App a = app("100.00", 95, 0);
        assertEquals(BudgetState.NORMAL, a.budgetStateOf(new BigDecimal("90")));
        assertEquals(BudgetState.WATCH, a.budgetStateOf(new BigDecimal("95")));
    }

    @Test
    void nullPct_fallsBackToEighty() {
        assertEquals(BudgetState.WATCH, app("100.00", null, 0).budgetStateOf(new BigDecimal("80")));
    }

    @Test
    void blocking_requiresBudgetStopAndOver() {
        assertTrue(app("100.00", 80, 1).budgetBlocking(new BigDecimal("100.01")), "硬停+超支才拦");
        assertFalse(app("100.00", 80, 1).budgetBlocking(new BigDecimal("99.99")), "未超支放行");
        assertFalse(app("100.00", 80, 0).budgetBlocking(new BigDecimal("999")), "未开硬停放行");
        assertFalse(app(null, 80, 1).budgetBlocking(new BigDecimal("999")), "未设预算不拦");
    }

    @Test
    void teamSameSemantics() {
        Team t = new Team();
        t.setId(2L);
        t.setName("t2");
        t.setBudgetLimit(new BigDecimal("10.00"));
        t.setBudgetAlertPct(80);
        t.setBudgetHardStop(1);
        assertEquals(BudgetState.OVER, t.budgetStateOf(new BigDecimal("10.01")));
        assertTrue(t.budgetBlocking(new BigDecimal("10.01")));
    }
}
