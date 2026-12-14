package com.scc.model;

// One row of the rentals table joined with the customer name and bike label.
public record Rental(int rental_id, int customer_id, String customer_name, int bike_id,
                     String bike_label, int user_id, String borrow_time, String due_time,
                     String return_time, double base_fee, double penalty_fee,
                     double total_amount, String payment_status) {

    public boolean isCancelled() {
        return "CANCELLED".equals(payment_status);
    }

    public boolean isActive() {
        return return_time == null && !isCancelled();
    }
}
