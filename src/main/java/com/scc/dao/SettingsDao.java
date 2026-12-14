package com.scc.dao;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;

// System-wide settings (currently the penalty multiplier used for late returns).
public class SettingsDao {

    public static final double DEFAULT_PENALTY_MULTIPLIER = 1.5;
    private final ActivityLogDao activityLogDao = new ActivityLogDao();

    public double getPenaltyMultiplier() {
        String sql = "SELECT setting_value FROM settings WHERE setting_key = 'penalty_multiplier'";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql);
             ResultSet rs = pstmt.executeQuery()) {
            if (rs.next()) {
                return Double.parseDouble(rs.getString("setting_value"));
            }
        } catch (SQLException | NumberFormatException e) {
            System.err.println("Error reading penalty multiplier: " + e.getMessage());
        }
        return DEFAULT_PENALTY_MULTIPLIER;
    }

    public boolean setPenaltyMultiplier(int staffId, double newValue) {
        double oldValue = getPenaltyMultiplier();
        String sql = "INSERT INTO settings(setting_key, setting_value) VALUES('penalty_multiplier', ?) "
                + "ON CONFLICT(setting_key) DO UPDATE SET setting_value = excluded.setting_value";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setString(1, String.valueOf(newValue));
            pstmt.executeUpdate();
        } catch (SQLException e) {
            System.err.println("Error updating penalty multiplier: " + e.getMessage());
            return false;
        }
        activityLogDao.logAction(staffId, "RATE_UPDATED",
                String.format("Staff [%d] changed penalty multiplier from %.2fx to %.2fx",
                        staffId, oldValue, newValue));
        return true;
    }
}
