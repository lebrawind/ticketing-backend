package com.khalouda.hotelhub.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.khalouda.hotelhub.model.entity.RefundRule;
import com.khalouda.hotelhub.model.entity.Session;
import com.khalouda.hotelhub.repository.RefundRuleRepository;
import com.khalouda.hotelhub.repository.SessionRepository;
import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Duration;
import java.time.LocalDateTime;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class RefundRuleService {

    /** Fee for refunding {@code amount} now: the matched rate and the resulting fee. */
    public record Fee(BigDecimal rate, BigDecimal amount) {
    }

    private final RefundRuleRepository refundRuleRepository;
    private final SessionRepository sessionRepository;

    public BigDecimal calculateFee(Long sessionId, BigDecimal amount) {
        Session session = sessionRepository.selectById(sessionId);
        return calculate(session == null ? null : session.getStartTime(), amount).amount();
    }

    public static long hoursUntil(LocalDateTime startTime) {
        if (startTime == null) {
            return 0;
        }
        return Math.max(0, Duration.between(LocalDateTime.now(), startTime).toHours());
    }

    /**
     * Picks the STANDARD rule with the largest {@code hours_before_start} that is still
     * within the remaining time, then applies its rate with the min/max fee bounds.
     */
    public Fee calculate(LocalDateTime sessionStart, BigDecimal amount) {
        RefundRule rule = refundRuleRepository.selectOne(new QueryWrapper<RefundRule>()
                .eq("scene", "STANDARD")
                .eq("enabled", true)
                .le("hours_before_start", hoursUntil(sessionStart))
                .orderByDesc("hours_before_start")
                .last("LIMIT 1"));
        if (rule == null || rule.getFeeRate() == null) {
            return new Fee(BigDecimal.ZERO, BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP));
        }
        BigDecimal fee = amount.multiply(rule.getFeeRate()).setScale(2, RoundingMode.HALF_UP);
        if (rule.getMinFee() != null && fee.compareTo(rule.getMinFee()) < 0) {
            fee = rule.getMinFee();
        }
        if (rule.getMaxFee() != null && rule.getMaxFee().signum() > 0 && fee.compareTo(rule.getMaxFee()) > 0) {
            fee = rule.getMaxFee();
        }
        if (fee.compareTo(amount) > 0) {
            fee = amount;
        }
        return new Fee(rule.getFeeRate(), fee);
    }
}
