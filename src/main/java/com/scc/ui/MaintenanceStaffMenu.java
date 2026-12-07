package com.scc.ui;

import com.scc.dao.UserDao;
import com.scc.model.User;

import java.util.Scanner;

public class MaintenanceStaffMenu {
    private final UserDao userDao;
    private final Scanner scanner;
    private final BicycleMenu bicycleMenu;

    public MaintenanceStaffMenu(UserDao userDao, Scanner scanner) {
        this.userDao = userDao;
        this.scanner = scanner;
        this.bicycleMenu = new BicycleMenu(scanner);
    }

    public void display(User staff) {
        boolean running = true;

        while (running) {
            System.out.println();
            System.out.println("========== MAINTENANCE STAFF MENU ==========");
            System.out.println("[1] Add New Bicycle");
            System.out.println("[2] View Bike Availability, Status and Rates");
            System.out.println("[3] Update Bike Status (Available / Under Maintenance)");
            System.out.println("[4] Log Repair Notes");
            System.out.println("[5] Retire Broken Bicycle (Soft Delete)");
            System.out.println("[0] Logout");
            System.out.print("Enter choice: ");

            switch (scanner.nextLine().trim()) {
                case "1" -> bicycleMenu.addBicycle(staff);
                case "2" -> bicycleMenu.viewBikes();
                case "3" -> bicycleMenu.updateBikeStatus(staff);
                case "4" -> bicycleMenu.logRepairNote(staff);
                case "5" -> bicycleMenu.retireBicycle(staff);
                case "0" -> {
                    System.out.println("Logging out... Goodbye!");
                    running = false;
                }
                default -> System.out.println("Invalid choice. Please enter a number from 0 to 5.");
            }
        }
    }
}