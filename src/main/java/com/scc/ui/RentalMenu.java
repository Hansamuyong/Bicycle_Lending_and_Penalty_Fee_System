package com.scc.ui;

import com.scc.dao.BicycleDao;
import com.scc.dao.CustomerDao;
import com.scc.dao.RentalDao;
import com.scc.dao.SettingsDao;
import com.scc.model.Bicycle;
import com.scc.model.Customer;
import com.scc.model.DailySummary;
import com.scc.model.Rental;
import com.scc.model.User;

import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.format.DateTimeParseException;
import java.util.List;
import java.util.Scanner;

// Rental screens: borrow, return (late fee and payment), cancel, rates and the daily report.
public class RentalMenu {
    private static final int MAX_HOURS = 72;

    private final Scanner scanner;
    private final RentalDao rentalDao = new RentalDao();
    private final CustomerDao customerDao = new CustomerDao();
    private final BicycleDao bicycleDao = new BicycleDao();
    private final SettingsDao settingsDao = new SettingsDao();

    public RentalMenu(Scanner scanner) {
        this.scanner = scanner;
    }

    // ================= BORROW (logged as RENTAL_CREATED) =================
    public void borrowBicycle(User staff) {
        System.out.println("\nBORROW A BICYCLE (enter 0 to cancel)");
        List<Bicycle> available = bicycleDao.getAllBicycles().stream()
                .filter(b -> b.status().equals("AVAILABLE")).toList();
        if (available.isEmpty()) {
            System.out.println("No bicycles are available right now.");
            return;
        }
        printBikeTable(available);

        Customer customer = selectCustomer();
        if (customer == null) { System.out.println("Borrow cancelled."); return; }
        double unpaid = rentalDao.getUnpaidReturnedBalance(customer.customer_id());
        if (unpaid > 0) {
            System.out.printf("%s has an unpaid balance of P%.2f. Settle it first (Search Customer History).%n",
                    customer.full_name(), unpaid);
            return;
        }

        Bicycle bike;
        while (true) {
            int bikeId = readIntInput("Enter Bike ID to borrow (0 to cancel): ");
            if (bikeId == 0) { System.out.println("Borrow cancelled."); return; }
            bike = available.stream().filter(b -> b.bike_id() == bikeId).findFirst().orElse(null);
            if (bike != null) break;
            System.out.println("Bike ID " + bikeId + " is not in the available list. Try again.");
        }

        int hours = readHours();
        if (hours == 0) { System.out.println("Borrow cancelled."); return; }

        double base = RentalDao.round2(bike.hourly_rate() * hours);
        String due = LocalDateTime.now().plusHours(hours).format(RentalDao.FMT);
        System.out.printf("%nSummary: %s borrows %s for %d hr(s) at P%.2f/hr%n", customer.full_name(),
                bike.brand_model(), hours, bike.hourly_rate());
        System.out.printf("Base fee: P%.2f | Due back: %s%n", base, due);
        System.out.printf("Late return penalty: P%.2f per overdue hour.%n",
                bike.hourly_rate() * settingsDao.getPenaltyMultiplier());
        System.out.print("Type YES to confirm: ");
        if (!scanner.nextLine().trim().equalsIgnoreCase("YES")) { System.out.println("Borrow cancelled."); return; }

        int rentalId = rentalDao.borrow(staff.user_id(), customer.customer_id(), bike.bike_id(), hours);
        if (rentalId > 0) {
            printReceipt(rentalDao.getRentalById(rentalId), "RENTAL SLIP");
            System.out.println("Success! Bike #" + bike.bike_id() + " is now RENTED.");
        } else {
            System.out.println("Borrow failed. The bike may no longer be available.");
        }
    }

    // ================= RETURN (BICYCLE_RETURNED + PAYMENT_RECEIVED) =================
    public void returnBicycle(User staff) {
        System.out.println("\nRETURN A BICYCLE");
        List<Rental> active = rentalDao.getActiveRentals();
        printRentalTable(active);
        if (active.isEmpty()) {
            return;
        }
        while (true) {
            int id = readIntInput("Enter Rental ID to return (0 to cancel): ");
            if (id == 0) { System.out.println("Return cancelled."); return; }
            Rental r = active.stream().filter(x -> x.rental_id() == id).findFirst().orElse(null);
            if (r == null) { System.out.println("Rental ID " + id + " is not an active rental. Try again."); continue; }

            LocalDateTime now = LocalDateTime.now();
            long late = RentalDao.overdueHours(r.due_time(), now);
            System.out.printf("Due: %s | Now: %s | Overdue hours: %d%n", r.due_time(),
                    now.format(RentalDao.FMT), late);
            System.out.print("Type YES to confirm the return: ");
            if (!scanner.nextLine().trim().equalsIgnoreCase("YES")) { System.out.println("Return cancelled."); return; }

            Rental done = rentalDao.returnBike(staff.user_id(), id);
            if (done == null) { System.out.println("Return failed. Please try again."); return; }
            printReceipt(done, "RETURN RECEIPT");
            collectPayment(staff, done, true);
            return;
        }
    }

    // Lets staff pay the unpaid returned rentals of one customer.
    public void settleUnpaid(User staff, int customerId) {
        List<Rental> unpaid = rentalDao.getRentalsByCustomer(customerId).stream()
                .filter(r -> r.return_time() != null && r.payment_status().equals("UNPAID")).toList();
        if (unpaid.isEmpty()) {
            return;
        }
        System.out.println("\nUNPAID RENTALS");
        printRentalTable(unpaid);
        while (true) {
            int id = readIntInput("Enter Rental ID to pay now (0 to skip): ");
            if (id == 0) return;
            Rental r = unpaid.stream().filter(x -> x.rental_id() == id).findFirst().orElse(null);
            if (r == null) { System.out.println("Please choose one of the unpaid rental IDs listed above."); continue; }
            collectPayment(staff, r, false);
            return;
        }
    }

    private void collectPayment(User staff, Rental r, boolean askChoice) {
        if (askChoice) {
            System.out.print("Payment: [1] Pay now  [2] Pay later: ");
            if (!scanner.nextLine().trim().equals("1")) {
                System.out.printf("Rental #%d left UNPAID (P%.2f due).%n", r.rental_id(), r.total_amount());
                return;
            }
        }
        while (true) {
            double cash = readMoney("Cash received (0 to pay later): ");
            if (cash == 0) {
                System.out.printf("Rental #%d left UNPAID (P%.2f due).%n", r.rental_id(), r.total_amount());
                return;
            }
            if (cash < r.total_amount()) {
                System.out.printf("Amount is less than the total due (P%.2f).%n", r.total_amount());
                continue;
            }
            if (rentalDao.recordPayment(staff.user_id(), r.rental_id(), cash)) {
                System.out.printf("Payment received. Change: P%.2f. Rental #%d is PAID.%n",
                        RentalDao.round2(cash - r.total_amount()), r.rental_id());
            } else {
                System.out.println("Payment could not be recorded.");
            }
            return;
        }
    }

    // ================= CANCEL (logged as RENTAL_CANCELLED) =================
    public void cancelRental(User staff, boolean owner) {
        System.out.println(owner ? "\nCANCEL INVALID RENTAL TRANSACTIONS" : "\nCANCEL INVALID / UNFULFILLED RENTAL");
        List<Rental> list = owner ? rentalDao.getRecentRentals() : rentalDao.getActiveRentals();
        printRentalTable(list);
        if (list.isEmpty()) {
            return;
        }
        while (true) {
            int id = readIntInput("Enter Rental ID to cancel (0 to cancel): ");
            if (id == 0) { System.out.println("Cancel aborted."); return; }
            Rental r = list.stream().filter(x -> x.rental_id() == id).findFirst().orElse(null);
            if (r == null) { System.out.println("Rental ID " + id + " is not in the list above. Try again."); continue; }
            System.out.println(r.isActive()
                    ? "This rental is still active: the bike will be set back to AVAILABLE."
                    : "This rental was already returned: its fees will be voided (set to P0.00).");
            System.out.print("Type YES to cancel Rental #" + id + ": ");
            if (!scanner.nextLine().trim().equalsIgnoreCase("YES")) { System.out.println("Cancel aborted."); return; }
            if (rentalDao.cancelRental(staff.user_id(), id, owner)) {
                System.out.println("Success! Rental #" + id + " has been cancelled.");
            } else {
                System.out.println("Cancel failed. Please try again.");
            }
            return;
        }
    }

    // ================= RATES (logged as RATE_UPDATED) =================
    public void updateRates(User owner) {
        boolean running = true;
        while (running) {
            System.out.println();
            System.out.println("========== UPDATE RENTAL / PENALTY RATES ==========");
            System.out.println("[1] View Current Rental and Penalty Rates");
            System.out.println("[2] Update a Bicycle's Hourly Rental Rate");
            System.out.println("[3] Update Penalty Multiplier");
            System.out.println("[0] Back");
            System.out.print("Enter choice: ");
            switch (scanner.nextLine().trim()) {
                case "1" -> viewRates();
                case "2" -> updateBikeRate(owner);
                case "3" -> updateMultiplier(owner);
                case "0" -> running = false;
                default -> System.out.println("Invalid choice. Please enter a number from 0 to 3.");
            }
        }
    }

    private void viewRates() {
        System.out.println("\nCURRENT RATES");
        printBikeTable(bicycleDao.getAllBicycles());
        System.out.printf("Penalty = overdue hours x booked hourly rate x %.2f%n", settingsDao.getPenaltyMultiplier());
    }

    private void updateBikeRate(User owner) {
        List<Bicycle> bikes = bicycleDao.getAllBicycles().stream().filter(b -> !b.status().equals("RETIRED")).toList();
        printBikeTable(bikes);
        if (bikes.isEmpty()) {
            return;
        }
        while (true) {
            int id = readIntInput("Enter Bike ID to change the rate (0 to cancel): ");
            if (id == 0) { System.out.println("Update cancelled."); return; }
            if (bikes.stream().noneMatch(b -> b.bike_id() == id)) {
                System.out.println("Bike ID " + id + " is not in the list above. Try again.");
                continue;
            }
            double rate = readPositive("New hourly rate in pesos (0 to cancel): ", Double.MAX_VALUE);
            if (rate == 0) { System.out.println("Update cancelled."); return; }
            if (bicycleDao.updateHourlyRate(owner.user_id(), id, rate)) {
                System.out.printf("Success! Bike #%d now costs P%.2f/hr (applies to new rentals only).%n", id, rate);
            } else {
                System.out.println("Update failed. Please try again.");
            }
            return;
        }
    }

    private void updateMultiplier(User owner) {
        System.out.printf("Current penalty multiplier: %.2fx%n", settingsDao.getPenaltyMultiplier());
        double value = readPositive("New multiplier between 1.0 and 10.0 (0 to cancel): ", 10.0);
        if (value == 0) { System.out.println("Update cancelled."); return; }
        if (value < 1.0) { System.out.println("The multiplier must be at least 1.0."); return; }
        if (settingsDao.setPenaltyMultiplier(owner.user_id(), value)) {
            System.out.printf("Success! Penalty is now %.2fx the hourly rate per overdue hour.%n", value);
        } else {
            System.out.println("Update failed. Please try again.");
        }
    }

    // ================= DAILY REPORT =================
    public void dailyReport() {
        String date;
        while (true) {
            System.out.print("Report date yyyy-MM-dd (Enter = today, 0 = cancel): ");
            String in = scanner.nextLine().trim();
            if (in.equals("0")) { System.out.println("Report cancelled."); return; }
            if (in.isEmpty()) { date = LocalDate.now().toString(); break; }
            try {
                date = LocalDate.parse(in).toString();
                break;
            } catch (DateTimeParseException e) {
                System.out.println("Invalid date. Use the format yyyy-MM-dd, e.g. 2026-12-11.");
            }
        }
        DailySummary s = rentalDao.getDailySummary(date);
        System.out.println();
        System.out.println("=========== DAILY RENTAL & PENALTY FEE SUMMARY ===========");
        System.out.println("Date                      : " + s.date());
        System.out.println("Bicycles borrowed         : " + s.borrowed());
        System.out.println("Bicycles returned         : " + s.returned());
        System.out.println("Cancelled rentals         : " + s.cancelled());
        System.out.printf("Rental (base) fees        : P%.2f%n", s.baseFees());
        System.out.printf("Penalty fees              : P%.2f%n", s.penaltyFees());
        System.out.printf("Total billed (returned)   : P%.2f%n", s.totalBilled());
        System.out.printf("Collected (PAID)          : P%.2f%n", s.collected());
        System.out.printf("Unpaid                    : P%.2f%n", s.unpaid());
        System.out.println("Overdue bikes right now   : " + s.overdueActive());
        System.out.println("==========================================================");
        System.out.println("Rentals returned on " + s.date() + ":");
        printRentalTable(rentalDao.getReturnedOn(date));
    }

    // ---------------- helpers ----------------
    private Customer selectCustomer() {
        while (true) {
            System.out.print("Enter Customer ID (S = search by name/contact, 0 = cancel): ");
            String in = scanner.nextLine().trim();
            if (in.equals("0")) return null;
            if (in.equalsIgnoreCase("S")) {
                System.out.print("Name or contact number: ");
                List<Customer> found = customerDao.search(scanner.nextLine().trim());
                CustomerMenu.printCustomerTable(found);
                continue;
            }
            try {
                Customer c = customerDao.getById(Integer.parseInt(in));
                if (c != null) return c;
                System.out.println("Customer not found. Try again or register the customer first.");
            } catch (NumberFormatException e) {
                System.out.println("Invalid input. Enter a customer ID, S or 0.");
            }
        }
    }

    private int readHours() {
        while (true) {
            int h = readIntInput("Rental hours, 1-" + MAX_HOURS + " (0 to cancel): ");
            if (h == 0) return 0;
            if (h >= 1 && h <= MAX_HOURS) return h;
            System.out.println("Hours must be between 1 and " + MAX_HOURS + ".");
        }
    }

    private int readIntInput(String prompt) {
        while (true) {
            System.out.print(prompt);
            try {
                return Integer.parseInt(scanner.nextLine().trim());
            } catch (NumberFormatException e) {
                System.out.println("Invalid input. Please enter a number.");
            }
        }
    }

    // Returns 0 to cancel, otherwise a number > 0.
    private double readMoney(String prompt) {
        return readPositive(prompt, Double.MAX_VALUE);
    }

    private double readPositive(String prompt, double max) {
        while (true) {
            System.out.print(prompt);
            try {
                double v = Double.parseDouble(scanner.nextLine().trim());
                if (Double.isNaN(v) || Double.isInfinite(v)) System.out.println("Invalid input. Please enter a number.");
                else if (v == 0) return 0;
                else if (v < 0) System.out.println("The amount must be greater than 0.");
                else if (v > max) System.out.println("The value must not be more than " + max + ".");
                else return v;
            } catch (NumberFormatException e) {
                System.out.println("Invalid input. Please enter a number.");
            }
        }
    }

    // ---------------- printing ----------------
    private void printReceipt(Rental r, String title) {
        LocalDateTime borrow = LocalDateTime.parse(r.borrow_time(), RentalDao.FMT);
        LocalDateTime due = LocalDateTime.parse(r.due_time(), RentalDao.FMT);
        long hours = Duration.between(borrow, due).toHours();
        System.out.println();
        System.out.println("============== " + title + " ==============");
        System.out.println("Rental #   : " + r.rental_id());
        System.out.println("Customer   : " + r.customer_name());
        System.out.println("Bicycle    : #" + r.bike_id() + " " + r.bike_label());
        System.out.println("Borrowed   : " + r.borrow_time());
        System.out.println("Due        : " + r.due_time());
        System.out.printf("Base fee   : P%.2f (%d hr x P%.2f)%n", r.base_fee(), hours, RentalDao.bookedRate(r));
        if (r.return_time() != null) {
            long late = RentalDao.overdueHours(r.due_time(), LocalDateTime.parse(r.return_time(), RentalDao.FMT));
            System.out.println("Returned   : " + r.return_time());
            System.out.printf("Penalty    : P%.2f (%d overdue hr x P%.2f x %.2f)%n", r.penalty_fee(), late,
                    RentalDao.bookedRate(r), settingsDao.getPenaltyMultiplier());
            System.out.printf("TOTAL DUE  : P%.2f%n", r.total_amount());
            System.out.println("Payment    : " + r.payment_status());
        }
        System.out.println("=====================================================");
    }

    static String statusOf(Rental r) {
        if (r.isCancelled()) return "CANCELLED";
        if (r.return_time() == null) {
            return RentalDao.overdueHours(r.due_time(), LocalDateTime.now()) > 0 ? "OVERDUE" : "ACTIVE";
        }
        return r.payment_status();
    }

    static void printRentalTable(List<Rental> rentals) {
        if (rentals == null || rentals.isEmpty()) {
            System.out.println("No rentals found.");
            return;
        }
        String format = "| %-5s | %-16s | %-16s | %-11s | %-11s | %-11s | %-10s | %-9s |%n";
        String border = "+-------+------------------+------------------+-------------+-------------+-------------+------------+-----------+";
        System.out.println(border);
        System.out.printf(format, "ID", "Customer", "Bicycle", "Borrowed", "Due", "Returned", "Total", "Status");
        System.out.println(border);
        for (Rental r : rentals) {
            System.out.printf(format, String.valueOf(r.rental_id()), cut(r.customer_name(), 16),
                    cut(r.bike_label(), 16), shortTime(r.borrow_time()), shortTime(r.due_time()),
                    shortTime(r.return_time()), String.format("P%.2f", r.total_amount()), statusOf(r));
        }
        System.out.println(border);
    }

    private void printBikeTable(List<Bicycle> bikes) {
        if (bikes == null || bikes.isEmpty()) {
            System.out.println("No bicycles found.");
            return;
        }
        String format = "| %-5s | %-20s | %-10s | %-10s | %-17s |%n";
        String border = "+-------+----------------------+------------+------------+-------------------+";
        System.out.println(border);
        System.out.printf(format, "ID", "Brand / Model", "Type", "Rate/hr", "Status");
        System.out.println(border);
        for (Bicycle b : bikes) {
            System.out.printf(format, String.valueOf(b.bike_id()), cut(b.brand_model(), 20),
                    cut(b.bike_type(), 10), String.format("P%.2f", b.hourly_rate()), b.status());
        }
        System.out.println(border);
    }

    private static String shortTime(String t) {
        return t == null ? "-" : t.substring(5, 16);
    }

    private static String cut(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max - 1) + "~";
    }
}
