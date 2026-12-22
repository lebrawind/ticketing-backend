package com.khalouda.hotelhub.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.model.entity.RefundRule;
import com.khalouda.hotelhub.model.entity.Session;
import com.khalouda.hotelhub.repository.RefundRuleRepository;
import com.khalouda.hotelhub.repository.SessionRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;

@Service
@RequiredArgsConstructor
public class RefundRuleService {

    private final RefundRuleRepository refundRuleRepository;
    private final SessionRepository sessionRepository;

    public BigDecimal calculateFee(Long sessionId, BigDecimal amount) {
        Session session = sessionRepository.selectById(sessionId);
        long hoursUntilStart = 0;
        if (session != null && session.getStartTime() != null) {
            hoursUntilStart = Math.max(0, Duration.between(LocalDateTime.now(), session.getStartTime()).toHours());
        }
        RefundRule rule = refundRuleRepository.selectOne(new QueryWrapper<RefundRule>()
                .eq("scene", "STANDARD")
                .eq("enabled", true)
                .le("hours_before_start", hoursUntilStart)
                .orderByDesc("hours_before_start")
                .last("LIMIT 1"));
        if (rule == null || rule.getFeeRate() == null) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        BigDecimal fee = amount.multiply(rule.getFeeRate()).setScale(2, RoundingMode.HALF_UP);
        if (rule.getMinFee() != null && fee.compareTo(rule.getMinFee()) < 0) {
            fee = rule.getMinFee();
        }
        if (rule.getMaxFee() != null && rule.getMaxFee().signum() > 0 && fee.compareTo(rule.getMaxFee()) > 0) {
            fee = rule.getMaxFee();
        }
        return fee;
    }
}
