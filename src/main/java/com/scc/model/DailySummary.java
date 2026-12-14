package com.scc.model;

public record DailySummary(String date, int borrowed, int returned, int cancelled,
                           double baseFees, double penaltyFees, double totalBilled,
                           double collected, double unpaid, int overdueActive) {
}
