package com.scc.dao;

import com.scc.model.Customer;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class CustomerDao {

    private final ActivityLogDao activityLogDao = new ActivityLogDao();

    // CREATE: returns the new customer ID, or -1 on error (logs CUSTOMER_REGISTERED).
    public int addCustomer(int staffId, String fullName, String contact, String idProof) {
        String sql = "INSERT INTO customers(full_name, contact_number, id_proof_details, date_registered) "
                + "VALUES (?, ?, ?, datetime('now', 'localtime'))";
        int customerId = -1;
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {
            pstmt.setString(1, fullName);
            pstmt.setString(2, contact);
            pstmt.setString(3, idProof);
            pstmt.executeUpdate();
            try (ResultSet keys = pstmt.getGeneratedKeys()) {
                if (keys.next()) {
                    customerId = keys.getInt(1);
                }
            }
        } catch (SQLException e) {
            System.err.println("Error adding customer: " + e.getMessage());
            return -1;
        }
        activityLogDao.logAction(staffId, "CUSTOMER_REGISTERED",
                "Staff [" + staffId + "] registered Customer #" + customerId + " " + fullName);
        return customerId;
    }

    public List<Customer> getAllCustomers() {
        return query("SELECT customer_id, full_name, contact_number, id_proof_details, date_registered "
                + "FROM customers ORDER BY customer_id", null);
    }

    // Search by name, contact number or exact customer ID.
    public List<Customer> search(String keyword) {
        String sql = "SELECT customer_id, full_name, contact_number, id_proof_details, date_registered "
                + "FROM customers WHERE full_name LIKE ? OR contact_number LIKE ? "
                + "OR CAST(customer_id AS TEXT) = ? ORDER BY customer_id";
        List<Customer> list = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, "%" + keyword + "%");
            pstmt.setString(2, "%" + keyword + "%");
            pstmt.setString(3, keyword);
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    list.add(map(rs));
                }
            }
        } catch (SQLException e) {
            System.err.println("Error searching customers: " + e.getMessage());
        }
        return list;
    }

    public Customer getById(int customerId) {
        List<Customer> list = query("SELECT customer_id, full_name, contact_number, id_proof_details, "
                + "date_registered FROM customers WHERE customer_id = ?", customerId);
        return list.isEmpty() ? null : list.get(0);
    }

    // UPDATE (logs CUSTOMER_UPDATED)
    public boolean updateCustomer(int staffId, int customerId, String fullName, String contact, String idProof) {
        String sql = "UPDATE customers SET full_name = ?, contact_number = ?, id_proof_details = ? "
                + "WHERE customer_id = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, fullName);
            pstmt.setString(2, contact);
            pstmt.setString(3, idProof);
            pstmt.setInt(4, customerId);
            if (pstmt.executeUpdate() == 0) {
                return false;
            }
        } catch (SQLException e) {
            System.err.println("Error updating customer: " + e.getMessage());
            return false;
        }
        activityLogDao.logAction(staffId, "CUSTOMER_UPDATED",
                "Staff [" + staffId + "] updated Customer #" + customerId + " (" + fullName + ")");
        return true;
    }

    // DELETE: only customers with no rental history can be removed.
    // Returns 1 = deleted, 0 = not found, -1 = has rentals or error.
    public int deleteCustomer(int staffId, int customerId) {
        try (Connection conn = DatabaseConnection.getConnection()) {
            try (PreparedStatement check = conn.prepareStatement(
                    "SELECT COUNT(*) FROM rentals WHERE customer_id = ?")) {
                check.setInt(1, customerId);
                try (ResultSet rs = check.executeQuery()) {
                    if (rs.next() && rs.getInt(1) > 0) {
                        return -1;
                    }
                }
            }
            try (PreparedStatement del = conn.prepareStatement("DELETE FROM customers WHERE customer_id = ?")) {
                del.setInt(1, customerId);
                if (del.executeUpdate() == 0) {
                    return 0;
                }
            }
        } catch (SQLException e) {
            System.err.println("Error deleting customer: " + e.getMessage());
            return -1;
        }
        activityLogDao.logAction(staffId, "CUSTOMER_DELETED",
                "Staff [" + staffId + "] deleted Customer #" + customerId);
        return 1;
    }

    private List<Customer> query(String sql, Integer id) {
        List<Customer> list = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            if (id != null) {
                pstmt.setInt(1, id);
            }
            try (ResultSet rs = pstmt.executeQuery()) {
                while (rs.next()) {
                    list.add(map(rs));
                }
            }
        } catch (SQLException e) {
            System.err.println("Error fetching customers: " + e.getMessage());
        }
        return list;
    }

    private Customer map(ResultSet rs) throws SQLException {
        return new Customer(rs.getInt("customer_id"), rs.getString("full_name"),
                rs.getString("contact_number"), rs.getString("id_proof_details"),
                rs.getString("date_registered"));
    }
}
