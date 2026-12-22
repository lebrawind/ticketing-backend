package com.khalouda.hotelhub.model.dto;

import java.math.BigDecimal;

public record RefundRequest(BigDecimal amount, String reason, String approvalId) {
}
