package com.scc.ui;

import com.scc.dao.BicycleDao;
import com.scc.model.Bicycle;
import com.scc.model.User;

import java.util.List;
import java.util.Scanner;

// Bicycle screens shared by the Owner and Maintenance menus (no SQL here, only DAO calls).
public class BicycleMenu {
    private final Scanner scanner;
    private final BicycleDao bicycleDao = new BicycleDao();

    public BicycleMenu(Scanner scanner) {
        this.scanner = scanner;
    }

    // Owner "Manage Bicycles" sub-menu.
    public void display(User user) {
        boolean running = true;
        while (running) {
            System.out.println();
            System.out.println("========== MANAGE BICYCLES ==========");
            System.out.println("[1] Add New Bicycle");
            System.out.println("[2] View Bike Availability, Status and Rates");
            System.out.println("[3] Update Bike Status");
            System.out.println("[4] Retire Bicycle (Soft Delete)");
            System.out.println("[0] Back");
            System.out.print("Enter choice: ");
            switch (scanner.nextLine().trim()) {
                case "1" -> addBicycle(user);
                case "2" -> viewBikes();
                case "3" -> updateBikeStatus(user);
                case "4" -> retireBicycle(user);
                case "0" -> running = false;
                default -> System.out.println("Invalid choice. Please enter a number from 0 to 4.");
            }
        }
    }

    // CREATE (logged as BICYCLE_ADDED)
    public void addBicycle(User staff) {
        System.out.println("\nADD NEW BICYCLE (enter 0 to cancel)");

        String brandModel = readRequired("Brand / model: ");
        if (brandModel == null) { System.out.println("Add bicycle cancelled."); return; }

        String bikeType = readRequired("Bike type (e.g. Mountain, Road, City): ");
        if (bikeType == null) { System.out.println("Add bicycle cancelled."); return; }

        double rate = readRate();
        if (rate == 0) { System.out.println("Add bicycle cancelled."); return; }

        if (bicycleDao.addBicycle(staff.user_id(), brandModel, bikeType, rate)) {
            System.out.println("Success! " + brandModel + " added at P" + String.format("%.2f", rate) + "/hr.");
        } else {
            System.out.println("Failed to add bicycle. Please try again.");
        }
    }

    // READ: fleet table plus summary line
    public void viewBikes() {
        System.out.println("\nBICYCLE FLEET");
        List<Bicycle> bikes = bicycleDao.getAllBicycles();
        printBikeTable(bikes);
        printSummary(bikes);
    }

    // UPDATE (logged as BIKE_STATUS_UPDATE)
    public void updateBikeStatus(User staff) {
        System.out.println("\nUPDATE BIKE STATUS");
        List<Bicycle> bikes = bicycleDao.getAllBicycles();
        printBikeTable(bikes);
        if (bikes.isEmpty()) {
            return;
        }

        while (true) {
            int bikeId = readIntInput("Enter Bike ID to update (0 to cancel): ");
            if (bikeId == 0) {
                System.out.println("Update cancelled.");
                return;
            }
            Bicycle target = findBike(bikes, bikeId);
            if (target == null) {
                System.out.println("Bike ID " + bikeId + " does not exist. Try again.");
                continue;
            }
            if (target.status().equals("RENTED") || target.status().equals("RETIRED")) {
                System.out.println("Bike #" + bikeId + " is " + target.status()
                        + " and its status cannot be changed here.");
                continue;
            }

            String newStatus = readBikeStatus();
            if (newStatus == null) {
                System.out.println("Update cancelled.");
                return;
            }
            if (bicycleDao.updateBikeStatus(staff.user_id(), bikeId, newStatus)) {
                System.out.println("Success! Bike #" + bikeId + " is now " + newStatus + ".");
            } else {
                System.out.println("Update failed. Please try again.");
            }
            return;
        }
    }

    // DELETE (soft delete: status RETIRED, logged as BICYCLE_RETIRED)
    public void retireBicycle(User staff) {
        System.out.println("\nRETIRE BICYCLE");
        List<Bicycle> bikes = bicycleDao.getAllBicycles();
        printBikeTable(bikes);
        if (bikes.isEmpty()) {
            return;
        }

        while (true) {
            int bikeId = readIntInput("Enter Bike ID to retire (0 to cancel): ");
            if (bikeId == 0) {
                System.out.println("Retire cancelled.");
                return;
            }
            Bicycle target = findBike(bikes, bikeId);
            if (target == null) {
                System.out.println("Bike ID " + bikeId + " does not exist. Try again.");
                continue;
            }
            if (target.status().equals("RENTED")) {
                System.out.println("Bike #" + bikeId + " is currently RENTED and cannot be retired.");
                continue;
            }
            if (target.status().equals("RETIRED")) {
                System.out.println("Bike #" + bikeId + " is already retired.");
                return;
            }

            System.out.print("Retire " + target.brand_model() + "? Type YES to confirm: ");
            if (!scanner.nextLine().trim().equalsIgnoreCase("YES")) {
                System.out.println("Retire cancelled.");
                return;
            }
            if (bicycleDao.retireBicycle(staff.user_id(), bikeId)) {
                System.out.println("Success! Bike #" + bikeId + " has been retired.");
            } else {
                System.out.println("Retire failed. Please try again.");
            }
            return;
        }
    }

    // Repair notes are saved in the audit log (REPAIR_NOTE).
    public void logRepairNote(User staff) {
        System.out.println("\nLOG REPAIR NOTES");
        List<Bicycle> bikes = bicycleDao.getAllBicycles();
        printBikeTable(bikes);
        if (bikes.isEmpty()) {
            return;
        }

        while (true) {
            int bikeId = readIntInput("Enter Bike ID (0 to cancel): ");
            if (bikeId == 0) {
                System.out.println("Repair note cancelled.");
                return;
            }
            if (findBike(bikes, bikeId) == null) {
                System.out.println("Bike ID " + bikeId + " does not exist. Try again.");
                continue;
            }
            String note = readRequired("Repair note (0 to cancel): ");
            if (note == null) {
                System.out.println("Repair note cancelled.");
                return;
            }
            if (bicycleDao.addRepairNote(staff.user_id(), bikeId, note)) {
                System.out.println("Success! Repair note saved for Bike #" + bikeId + ".");
            } else {
                System.out.println("Failed to save repair note.");
            }
            return;
        }
    }

    // ---------------- input validation ----------------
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

    // Returns null when 0 is entered.
    private String readRequired(String prompt) {
        while (true) {
            System.out.print(prompt);
            String value = scanner.nextLine().trim();
            if (value.equals("0")) return null;
            if (!value.isEmpty()) return value;
            System.out.println("This field is required.");
        }
    }

    // Returns 0 when cancelled; otherwise a positive hourly rate.
    private double readRate() {
        while (true) {
            System.out.print("Hourly rate in pesos (0 to cancel): ");
            try {
                double rate = Double.parseDouble(scanner.nextLine().trim());
                if (Double.isNaN(rate) || Double.isInfinite(rate)) {
                    System.out.println("Invalid input. Please enter a number.");
                } else if (rate == 0) {
                    return 0;
                } else if (rate > 0) {
                    return rate;
                } else {
                    System.out.println("Rate must be greater than 0.");
                }
            } catch (NumberFormatException e) {
                System.out.println("Invalid input. Please enter a number.");
            }
        }
    }

    // Returns null when 0 is entered.
    private String readBikeStatus() {
        while (true) {
            System.out.print("New status - [1] AVAILABLE  [2] UNDER_MAINTENANCE  [0] Cancel: ");
            switch (scanner.nextLine().trim()) {
                case "1": return "AVAILABLE";
                case "2": return "UNDER_MAINTENANCE";
                case "0": return null;
                default: System.out.println("Invalid choice. Please enter 0, 1 or 2.");
            }
        }
    }

    // ---------------- helpers / printing ----------------
    private Bicycle findBike(List<Bicycle> bikes, int bikeId) {
        for (Bicycle b : bikes) {
            if (b.bike_id() == bikeId) return b;
        }
        return null;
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
            System.out.printf(format,
                    String.valueOf(b.bike_id()),
                    truncate(b.brand_model(), 20),
                    truncate(b.bike_type(), 10),
                    String.format("P%.2f", b.hourly_rate()),
                    b.status());
        }
        System.out.println(border);
    }

    private void printSummary(List<Bicycle> bikes) {
        if (bikes == null || bikes.isEmpty()) return;
        int available = 0, rented = 0, maintenance = 0, retired = 0;
        double totalRate = 0;
        for (Bicycle b : bikes) {
            totalRate += b.hourly_rate();
            switch (b.status()) {
                case "AVAILABLE" -> available++;
                case "RENTED" -> rented++;
                case "UNDER_MAINTENANCE" -> maintenance++;
                case "RETIRED" -> retired++;
                default -> { }
            }
        }
        System.out.printf("Total: %d | Available: %d | Rented: %d | Under Maintenance: %d | Retired: %d | Avg Rate: P%.2f/hr%n",
                bikes.size(), available, rented, maintenance, retired, totalRate / bikes.size());
    }

    private String truncate(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max - 1) + "~";
    }
}