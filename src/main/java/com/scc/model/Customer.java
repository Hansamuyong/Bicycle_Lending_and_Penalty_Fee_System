package com.scc.model;

public record Customer(int customer_id, String full_name, String contact_number,
                       String id_proof_details, String date_registered) {
}
