package com.scc.ui;

import com.scc.dao.UserDao;
import com.scc.model.User;

import java.util.Scanner;

public class CounterStaffMenu {
    private final UserDao userDao;
    private final Scanner scanner;
    private final CustomerMenu customerMenu;
    private final BicycleMenu bicycleMenu;
    private final RentalMenu rentalMenu;

    public CounterStaffMenu(UserDao userDao, Scanner scanner) {
        this.userDao = userDao;
        this.scanner = scanner;
        this.customerMenu = new CustomerMenu(scanner);
        this.bicycleMenu = new BicycleMenu(scanner);
        this.rentalMenu = new RentalMenu(scanner);
    }

    public void display(User staff) {
        boolean running = true;

        while (running) {
            System.out.println();
            System.out.println("========== COUNTER STAFF MENU ==========");
            System.out.println("[1] Register New Customer");
            System.out.println("[2] Edit Customer Details");
            System.out.println("[3] Search Customer Borrowing History / Overdue Balance");
            System.out.println("[4] View Bike Availability, Status and Rates");
            System.out.println("[5] Borrow a Bicycle (Create Rental)");
            System.out.println("[6] Return a Bicycle (Late Fee and Payment)");
            System.out.println("[7] Cancel Invalid / Unfulfilled Rental");
            System.out.println("[0] Logout");
            System.out.print("Enter choice: ");

            String input = scanner.nextLine().trim();

            switch (input) {
                case "1":
                    customerMenu.registerCustomer(staff);
                    break;
                case "2":
                    customerMenu.editCustomer(staff);
                    break;
                case "3":
                    customerMenu.searchHistory(staff);
                    break;
                case "4":
                    bicycleMenu.viewBikes();
                    break;
                case "5":
                    rentalMenu.borrowBicycle(staff);
                    break;
                case "6":
                    rentalMenu.returnBicycle(staff);
                    break;
                case "7":
                    rentalMenu.cancelRental(staff, false);
                    break;
                case "0":
                    System.out.println("Logging out... Goodbye!");
                    running = false;
                    break;
                default:
                    System.out.println("Invalid choice. Please enter a number from 0 to 7.");
            }
        }
    }
}