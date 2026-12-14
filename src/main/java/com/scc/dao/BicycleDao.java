package com.scc.dao;

import com.scc.model.Bicycle;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.List;

public class BicycleDao {

    private final ActivityLogDao activityLogDao = new ActivityLogDao();

    // CORE BUSINESS PROCESS: register a new bicycle in the fleet (logs BICYCLE_ADDED).
    public boolean addBicycle(int staffId, String brandModel, String bikeType, double hourlyRate) {
        String sql = "INSERT INTO bicycles(brand_model, bike_type, hourly_rate, status) "
                + "VALUES (?, ?, ?, 'AVAILABLE')";

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql, Statement.RETURN_GENERATED_KEYS)) {

            pstmt.setString(1, brandModel);
            pstmt.setString(2, bikeType);
            pstmt.setDouble(3, hourlyRate);
            pstmt.executeUpdate();

            int bikeId = -1;
            try (ResultSet keys = pstmt.getGeneratedKeys()) {
                if (keys.next()) {
                    bikeId = keys.getInt(1);
                }
            }

            activityLogDao.logAction(staffId, "BICYCLE_ADDED",
                    String.format("Staff [%d] added Bike #%d %s (%s) at P%.2f/hr",
                            staffId, bikeId, brandModel, bikeType, hourlyRate));
            return true;
        } catch (SQLException e) {
            System.err.println("Error adding bicycle: " + e.getMessage());
            return false;
        }
    }

    public List<Bicycle> getAllBicycles() {
        String sql = "SELECT bike_id, brand_model, bike_type, hourly_rate, status "
                + "FROM bicycles ORDER BY bike_id";
        List<Bicycle> bikes = new ArrayList<>();

        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql);
             ResultSet rs = pstmt.executeQuery()) {

            while (rs.next()) {
                bikes.add(new Bicycle(
                        rs.getInt("bike_id"),
                        rs.getString("brand_model"),
                        rs.getString("bike_type"),
                        rs.getDouble("hourly_rate"),
                        rs.getString("status")));
            }
        } catch (SQLException e) {
            System.err.println("Error fetching bicycles: " + e.getMessage());
        }
        return bikes;
    }

    public boolean updateBikeStatus(int staffId, int bikeId, String newStatus) {
        String selectSql = "SELECT status FROM bicycles WHERE bike_id = ?";
        String updateSql = "UPDATE bicycles SET status = ? WHERE bike_id = ?";

        try (Connection conn = DatabaseConnection.getConnection()) {
            String oldStatus;
            try (PreparedStatement select = conn.prepareStatement(selectSql)) {
                select.setInt(1, bikeId);
                try (ResultSet rs = select.executeQuery()) {
                    if (!rs.next()) {
                        return false;
                    }
                    oldStatus = rs.getString("status");
                }
            }

            try (PreparedStatement update = conn.prepareStatement(updateSql)) {
                update.setString(1, newStatus.toUpperCase());
                update.setInt(2, bikeId);
                if (update.executeUpdate() == 0) {
                    return false;
                }
            }

            activityLogDao.logAction(staffId, "BIKE_STATUS_UPDATE",
                    "Updated Bike #" + bikeId + " status from " + oldStatus
                            + " to " + newStatus.toUpperCase());
            return true;
        } catch (SQLException e) {
            System.err.println("Error updating bike status: " + e.getMessage());
            return false;
        }
    }

    // SOFT DELETE: marks a bicycle RETIRED (row is kept for rental history). Logs BICYCLE_RETIRED.
    public boolean retireBicycle(int staffId, int bikeId) {
        String selectSql = "SELECT status FROM bicycles WHERE bike_id = ?";
        String updateSql = "UPDATE bicycles SET status = 'RETIRED' WHERE bike_id = ?";

        try (Connection conn = DatabaseConnection.getConnection()) {
            try (PreparedStatement select = conn.prepareStatement(selectSql)) {
                select.setInt(1, bikeId);
                try (ResultSet rs = select.executeQuery()) {
                    if (!rs.next()) {
                        return false;
                    }
                    String status = rs.getString("status");
                    if (status.equals("RENTED") || status.equals("RETIRED")) {
                        return false;
                    }
                }
            }
            try (PreparedStatement update = conn.prepareStatement(updateSql)) {
                update.setInt(1, bikeId);
                if (update.executeUpdate() == 0) {
                    return false;
                }
            }
            activityLogDao.logAction(staffId, "BICYCLE_RETIRED",
                    "Staff [" + staffId + "] retired Bike #" + bikeId);
            return true;
        } catch (SQLException e) {
            System.err.println("Error retiring bicycle: " + e.getMessage());
            return false;
        }
    }

    // Repair notes are stored in the audit trail as REPAIR_NOTE entries.
    public boolean addRepairNote(int staffId, int bikeId, String note) {
        String sql = "SELECT 1 FROM bicycles WHERE bike_id = ?";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement pstmt = conn.prepareStatement(sql)) {
            pstmt.setInt(1, bikeId);
            try (ResultSet rs = pstmt.executeQuery()) {
                if (!rs.next()) {
                    return false;
                }
            }
        } catch (SQLException e) {
            System.err.println("Error checking bicycle: " + e.getMessage());
            return false;
        }
        return activityLogDao.logAction(staffId, "REPAIR_NOTE",
                "Bike #" + bikeId + " repair note: " + note);
    }

    // Owner rate update: changes the hourly rental rate of a bicycle that is not retired (logs RATE_UPDATED).
    public boolean updateHourlyRate(int staffId, int bikeId, double newRate) {
        String selectSql = "SELECT hourly_rate, status FROM bicycles WHERE bike_id = ?";
        String updateSql = "UPDATE bicycles SET hourly_rate = ? WHERE bike_id = ?";
        double oldRate;
        try (Connection conn = DatabaseConnection.getConnection()) {
            try (PreparedStatement select = conn.prepareStatement(selectSql)) {
                select.setInt(1, bikeId);
                try (ResultSet rs = select.executeQuery()) {
                    if (!rs.next() || "RETIRED".equals(rs.getString("status"))) {
                        return false;
                    }
                    oldRate = rs.getDouble("hourly_rate");
                }
            }
            try (PreparedStatement update = conn.prepareStatement(updateSql)) {
                update.setDouble(1, newRate);
                update.setInt(2, bikeId);
                if (update.executeUpdate() == 0) {
                    return false;
                }
            }
        } catch (SQLException e) {
            System.err.println("Error updating hourly rate: " + e.getMessage());
            return false;
        }
        activityLogDao.logAction(staffId, "RATE_UPDATED",
                String.format("Staff [%d] changed Bike #%d rate from P%.2f to P%.2f per hour",
                        staffId, bikeId, oldRate, newRate));
        return true;
    }
}
