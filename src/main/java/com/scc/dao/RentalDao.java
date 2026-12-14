package com.scc.dao;

import com.scc.model.DailySummary;
import com.scc.model.Rental;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.List;

// CORE BUSINESS PROCESSES: borrow, return (late fee), payment and cancellation of rentals.
public class RentalDao {

    public static final DateTimeFormatter FMT = DateTimeFormatter.ofPattern("yyyy-MM-dd HH:mm:ss");

    private static final String SELECT =
            "SELECT r.rental_id, r.customer_id, c.full_name, r.bike_id, b.brand_model, r.user_id, "
                    + "r.borrow_time, r.due_time, r.return_time, r.base_fee, r.penalty_fee, r.total_amount, "
                    + "r.payment_status FROM rentals r "
                    + "JOIN customers c ON c.customer_id = r.customer_id "
                    + "JOIN bicycles b ON b.bike_id = r.bike_id ";

    private final ActivityLogDao activityLogDao = new ActivityLogDao();
    private final SettingsDao settingsDao = new SettingsDao();

    // ---------------- fee formulas ----------------
    public static double round2(double value) {
        return Math.round(value * 100.0) / 100.0;
    }

    // Hourly rate that applied when the bike was borrowed = base_fee / booked hours.
    public static double bookedRate(Rental r) {
        long hours = Duration.between(LocalDateTime.parse(r.borrow_time(), FMT),
                LocalDateTime.parse(r.due_time(), FMT)).toHours();
        return hours <= 0 ? 0 : r.base_fee() / hours;
    }

    // Every started hour after the due time counts as one overdue hour.
    public static long overdueHours(String dueTime, LocalDateTime when) {
        long seconds = Duration.between(LocalDateTime.parse(dueTime, FMT), when).getSeconds();
        return seconds <= 0 ? 0 : (long) Math.ceil(seconds / 3600.0);
    }

    // Penalty = overdue hours x booked hourly rate x penalty multiplier.
    public double penaltyAt(Rental r, LocalDateTime when) {
        return round2(overdueHours(r.due_time(), when) * bookedRate(r) * settingsDao.getPenaltyMultiplier());
    }

    // ---------------- borrow ----------------
    // Returns the new rental ID, or -1 if the bike/customer is not valid. Logs RENTAL_CREATED.
    public int borrow(int staffId, int customerId, int bikeId, int hours) {
        int rentalId;
        double base;
        String due;
        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                double rate;
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT hourly_rate, status FROM bicycles WHERE bike_id = ?")) {
                    ps.setInt(1, bikeId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next() || !"AVAILABLE".equals(rs.getString("status"))) {
                            conn.rollback();
                            return -1;
                        }
                        rate = rs.getDouble("hourly_rate");
                    }
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "SELECT 1 FROM customers WHERE customer_id = ?")) {
                    ps.setInt(1, customerId);
                    try (ResultSet rs = ps.executeQuery()) {
                        if (!rs.next()) {
                            conn.rollback();
                            return -1;
                        }
                    }
                }
                LocalDateTime now = LocalDateTime.now();
                due = now.plusHours(hours).format(FMT);
                base = round2(rate * hours);
                try (PreparedStatement ps = conn.prepareStatement(
                        "INSERT INTO rentals(customer_id, bike_id, user_id, borrow_time, due_time, "
                                + "base_fee, penalty_fee, total_amount, payment_status) "
                                + "VALUES (?, ?, ?, ?, ?, ?, 0, ?, 'UNPAID')", Statement.RETURN_GENERATED_KEYS)) {
                    ps.setInt(1, customerId);
                    ps.setInt(2, bikeId);
                    ps.setInt(3, staffId);
                    ps.setString(4, now.format(FMT));
                    ps.setString(5, due);
                    ps.setDouble(6, base);
                    ps.setDouble(7, base);
                    ps.executeUpdate();
                    try (ResultSet keys = ps.getGeneratedKeys()) {
                        keys.next();
                        rentalId = keys.getInt(1);
                    }
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE bicycles SET status = 'RENTED' WHERE bike_id = ? AND status = 'AVAILABLE'")) {
                    ps.setInt(1, bikeId);
                    if (ps.executeUpdate() == 0) {
                        conn.rollback();
                        return -1;
                    }
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("Error creating rental: " + e.getMessage());
            return -1;
        }
        activityLogDao.logAction(staffId, "RENTAL_CREATED",
                String.format("Rental #%d: Customer #%d borrowed Bike #%d for %d hr(s), due %s, base fee P%.2f",
                        rentalId, customerId, bikeId, hours, due, base));
        return rentalId;
    }

    // ---------------- return ----------------
    // Closes an active rental, computes the penalty, frees the bike. Returns the updated rental or null.
    public Rental returnBike(int staffId, int rentalId) {
        Rental updated;
        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                Rental r = fetchOne(conn, rentalId);
                if (r == null || !r.isActive()) {
                    conn.rollback();
                    return null;
                }
                LocalDateTime now = LocalDateTime.now();
                double penalty = penaltyAt(r, now);
                double total = round2(r.base_fee() + penalty);
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE rentals SET return_time = ?, penalty_fee = ?, total_amount = ? "
                                + "WHERE rental_id = ? AND return_time IS NULL")) {
                    ps.setString(1, now.format(FMT));
                    ps.setDouble(2, penalty);
                    ps.setDouble(3, total);
                    ps.setInt(4, rentalId);
                    ps.executeUpdate();
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE bicycles SET status = 'AVAILABLE' WHERE bike_id = ? AND status = 'RENTED'")) {
                    ps.setInt(1, r.bike_id());
                    ps.executeUpdate();
                }
                conn.commit();
                updated = fetchOne(conn, rentalId);
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("Error returning bicycle: " + e.getMessage());
            return null;
        }
        activityLogDao.logAction(staffId, "BICYCLE_RETURNED",
                String.format("Rental #%d: Bike #%d returned. Base P%.2f + Penalty P%.2f = Total P%.2f",
                        rentalId, updated.bike_id(), updated.base_fee(), updated.penalty_fee(),
                        updated.total_amount()));
        return updated;
    }

    // ---------------- payment ----------------
    public boolean recordPayment(int staffId, int rentalId, double amountPaid) {
        Rental r = getRentalById(rentalId);
        String sql = "UPDATE rentals SET payment_status = 'PAID' "
                + "WHERE rental_id = ? AND return_time IS NOT NULL AND payment_status = 'UNPAID'";
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            ps.setInt(1, rentalId);
            if (ps.executeUpdate() == 0) {
                return false;
            }
        } catch (SQLException e) {
            System.err.println("Error recording payment: " + e.getMessage());
            return false;
        }
        activityLogDao.logAction(staffId, "PAYMENT_RECEIVED",
                String.format("Rental #%d paid. Amount due P%.2f, received P%.2f",
                        rentalId, r.total_amount(), amountPaid));
        return true;
    }

    // ---------------- cancel ----------------
    // Counter staff may cancel active rentals only; the owner may cancel any non-cancelled rental.
    public boolean cancelRental(int staffId, int rentalId, boolean ownerOverride) {
        Rental r;
        try (Connection conn = DatabaseConnection.getConnection()) {
            conn.setAutoCommit(false);
            try {
                r = fetchOne(conn, rentalId);
                if (r == null || r.isCancelled() || (!ownerOverride && !r.isActive())) {
                    conn.rollback();
                    return false;
                }
                try (PreparedStatement ps = conn.prepareStatement(
                        "UPDATE rentals SET payment_status = 'CANCELLED', base_fee = 0, penalty_fee = 0, "
                                + "total_amount = 0 WHERE rental_id = ?")) {
                    ps.setInt(1, rentalId);
                    ps.executeUpdate();
                }
                if (r.isActive()) {
                    try (PreparedStatement ps = conn.prepareStatement(
                            "UPDATE bicycles SET status = 'AVAILABLE' WHERE bike_id = ? AND status = 'RENTED'")) {
                        ps.setInt(1, r.bike_id());
                        ps.executeUpdate();
                    }
                }
                conn.commit();
            } catch (SQLException e) {
                conn.rollback();
                throw e;
            }
        } catch (SQLException e) {
            System.err.println("Error cancelling rental: " + e.getMessage());
            return false;
        }
        activityLogDao.logAction(staffId, "RENTAL_CANCELLED",
                String.format("Rental #%d (Customer #%d, Bike #%d) cancelled. Original total P%.2f",
                        rentalId, r.customer_id(), r.bike_id(), r.total_amount()));
        return true;
    }

    // ---------------- reads ----------------
    public Rental getRentalById(int rentalId) {
        try (Connection conn = DatabaseConnection.getConnection()) {
            return fetchOne(conn, rentalId);
        } catch (SQLException e) {
            System.err.println("Error fetching rental: " + e.getMessage());
            return null;
        }
    }

    public List<Rental> getActiveRentals() {
        return list(SELECT + "WHERE r.return_time IS NULL AND r.payment_status <> 'CANCELLED' "
                + "ORDER BY r.due_time", null);
    }

    public List<Rental> getRentalsByCustomer(int customerId) {
        return list(SELECT + "WHERE r.customer_id = ? ORDER BY r.rental_id DESC", customerId);
    }

    public List<Rental> getRecentRentals() {
        return list(SELECT + "WHERE r.payment_status <> 'CANCELLED' ORDER BY r.rental_id DESC LIMIT 30", null);
    }

    public List<Rental> getReturnedOn(String date) {
        return list(SELECT + "WHERE date(r.return_time) = '" + sanitize(date)
                + "' AND r.payment_status <> 'CANCELLED' ORDER BY r.return_time", null);
    }

    // Unpaid fees of rentals that were already returned.
    public double getUnpaidReturnedBalance(int customerId) {
        double sum = 0;
        for (Rental r : getRentalsByCustomer(customerId)) {
            if (r.return_time() != null && "UNPAID".equals(r.payment_status())) {
                sum += r.total_amount();
            }
        }
        return round2(sum);
    }

    // Outstanding balance = unpaid returned rentals + penalty accrued so far on overdue active rentals.
    public double getOutstandingBalance(int customerId) {
        double sum = getUnpaidReturnedBalance(customerId);
        LocalDateTime now = LocalDateTime.now();
        for (Rental r : getRentalsByCustomer(customerId)) {
            if (r.isActive()) {
                sum += penaltyAt(r, now);
            }
        }
        return round2(sum);
    }

    // ---------------- daily report ----------------
    public DailySummary getDailySummary(String date) {
        String d = sanitize(date);
        int borrowed = count("SELECT COUNT(*) FROM rentals WHERE date(borrow_time) = '" + d
                + "' AND payment_status <> 'CANCELLED'");
        int returned = count("SELECT COUNT(*) FROM rentals WHERE date(return_time) = '" + d
                + "' AND payment_status <> 'CANCELLED'");
        int cancelled = count("SELECT COUNT(*) FROM rentals WHERE date(borrow_time) = '" + d
                + "' AND payment_status = 'CANCELLED'");
        double base = sum("SELECT COALESCE(SUM(base_fee),0) FROM rentals WHERE date(return_time) = '" + d
                + "' AND payment_status <> 'CANCELLED'");
        double penalty = sum("SELECT COALESCE(SUM(penalty_fee),0) FROM rentals WHERE date(return_time) = '" + d
                + "' AND payment_status <> 'CANCELLED'");
        double collected = sum("SELECT COALESCE(SUM(total_amount),0) FROM rentals WHERE date(return_time) = '" + d
                + "' AND payment_status = 'PAID'");
        double billed = round2(base + penalty);
        int overdue = 0;
        LocalDateTime now = LocalDateTime.now();
        for (Rental r : getActiveRentals()) {
            if (overdueHours(r.due_time(), now) > 0) {
                overdue++;
            }
        }
        return new DailySummary(d, borrowed, returned, cancelled, round2(base), round2(penalty),
                billed, round2(collected), round2(billed - collected), overdue);
    }

    // ---------------- helpers ----------------
    private String sanitize(String date) {
        return java.time.LocalDate.parse(date).toString();   // throws if not a real yyyy-MM-dd date
    }

    private int count(String sql) {
        return (int) Math.round(sum(sql));
    }

    private double sum(String sql) {
        try (Connection conn = DatabaseConnection.getConnection();
             Statement st = conn.createStatement();
             ResultSet rs = st.executeQuery(sql)) {
            return rs.next() ? rs.getDouble(1) : 0;
        } catch (SQLException e) {
            System.err.println("Error running report query: " + e.getMessage());
            return 0;
        }
    }

    private Rental fetchOne(Connection conn, int rentalId) throws SQLException {
        try (PreparedStatement ps = conn.prepareStatement(SELECT + "WHERE r.rental_id = ?")) {
            ps.setInt(1, rentalId);
            try (ResultSet rs = ps.executeQuery()) {
                return rs.next() ? map(rs) : null;
            }
        }
    }

    private List<Rental> list(String sql, Integer param) {
        List<Rental> rentals = new ArrayList<>();
        try (Connection conn = DatabaseConnection.getConnection();
             PreparedStatement ps = conn.prepareStatement(sql)) {
            if (param != null) {
                ps.setInt(1, param);
            }
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    rentals.add(map(rs));
                }
            }
        } catch (SQLException e) {
            System.err.println("Error fetching rentals: " + e.getMessage());
        }
        return rentals;
    }

    private Rental map(ResultSet rs) throws SQLException {
        return new Rental(rs.getInt("rental_id"), rs.getInt("customer_id"), rs.getString("full_name"),
                rs.getInt("bike_id"), rs.getString("brand_model"), rs.getInt("user_id"),
                rs.getString("borrow_time"), rs.getString("due_time"), rs.getString("return_time"),
                rs.getDouble("base_fee"), rs.getDouble("penalty_fee"), rs.getDouble("total_amount"),
                rs.getString("payment_status"));
    }
}
