package com.scc.ui;

import com.scc.dao.UserDao;
import com.scc.model.User;

import java.util.Scanner;

public class OwnerMenu {
    private final UserDao userDao;
    private final Scanner scanner;
    private final AdminMenu adminMenu;
    private final BicycleMenu bicycleMenu;

    public OwnerMenu(UserDao userDao, Scanner scanner) {
        this.userDao = userDao;
        this.scanner = scanner;
        this.adminMenu = new AdminMenu(userDao, scanner);
        this.bicycleMenu = new BicycleMenu(scanner);
    }

    public void display(User owner) {
        boolean running = true;

        while (running) {
            System.out.println();
            System.out.println("========== SHOP OWNER MENU ==========");
            System.out.println("[1] Manage Staff Accounts (Approve / Update Role & Status)");
            System.out.println("[2] Manage Bicycles");
            System.out.println("[3] View Bike Availability, Status and Rates");
            System.out.println("[4] Update Rental / Penalty Rates");
            System.out.println("[5] Manage Customers");
            System.out.println("[6] Cancel Invalid Rental Transactions");
            System.out.println("[7] Daily Rental & Penalty Fee Summary Report");
            System.out.println("[8] View System Audit Logs");
            System.out.println("[0] Logout");
            System.out.print("Enter choice: ");

            String input = scanner.nextLine().trim();

            switch (input) {
                case "1":
                    adminMenu.display(owner);
                    break;
                case "8":
                    adminMenu.viewAuditLogs(owner);
                    break;
                case "2":
                    bicycleMenu.display(owner);
                    break;
                case "3":
                    bicycleMenu.viewBikes();
                    break;
                case "4":
                case "5":
                case "6":
                case "7":
                    comingSoon();
                    break;
                case "0":
                    System.out.println("Logging out... Goodbye!");
                    running = false;
                    break;
                default:
                    System.out.println("Invalid choice. Please enter a number from 0 to 8.");
            }
        }
    }

    private void comingSoon() {
        System.out.println(">> Coming soon.");
    }
}