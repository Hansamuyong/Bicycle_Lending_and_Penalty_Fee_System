package com.scc.ui;

import com.scc.dao.CustomerDao;
import com.scc.dao.RentalDao;
import com.scc.model.Customer;
import com.scc.model.Rental;
import com.scc.model.User;

import java.util.List;
import java.util.Scanner;

// Customer screens shared by the Owner and Counter Staff menus (no SQL here, only DAO calls).
public class CustomerMenu {
    private final Scanner scanner;
    private final CustomerDao customerDao = new CustomerDao();
    private final RentalDao rentalDao = new RentalDao();
    private final RentalMenu rentalMenu;

    public CustomerMenu(Scanner scanner) {
        this.scanner = scanner;
        this.rentalMenu = new RentalMenu(scanner);
    }

    // Owner "Manage Customers" sub-menu.
    public void display(User user) {
        boolean running = true;
        while (running) {
            System.out.println();
            System.out.println("========== MANAGE CUSTOMERS ==========");
            System.out.println("[1] Register New Customer");
            System.out.println("[2] View All Customers");
            System.out.println("[3] Edit Customer Details");
            System.out.println("[4] Search Customer Borrowing History / Overdue Balance");
            System.out.println("[5] Delete Customer (no rental history only)");
            System.out.println("[0] Back");
            System.out.print("Enter choice: ");
            switch (scanner.nextLine().trim()) {
                case "1" -> registerCustomer(user);
                case "2" -> viewCustomers();
                case "3" -> editCustomer(user);
                case "4" -> searchHistory(user);
                case "5" -> deleteCustomer(user);
                case "0" -> running = false;
                default -> System.out.println("Invalid choice. Please enter a number from 0 to 5.");
            }
        }
    }

    // CREATE (logged as CUSTOMER_REGISTERED)
    public void registerCustomer(User staff) {
        System.out.println("\nREGISTER NEW CUSTOMER (enter 0 to cancel)");
        String name = readRequired("Full name: ");
        if (name == null) { System.out.println("Registration cancelled."); return; }
        String contact = readContact("Contact number: ", false);
        if (contact == null) { System.out.println("Registration cancelled."); return; }
        System.out.print("ID proof details (e.g. Driver's License No.; Enter to skip): ");
        String idProof = scanner.nextLine().trim();
        if (idProof.equals("0")) { System.out.println("Registration cancelled."); return; }

        int id = customerDao.addCustomer(staff.user_id(), name, contact, idProof.isEmpty() ? null : idProof);
        if (id > 0) {
            System.out.println("Success! " + name + " registered as Customer #" + id + ".");
        } else {
            System.out.println("Failed to register customer. Please try again.");
        }
    }

    // READ
    public void viewCustomers() {
        System.out.println("\nALL CUSTOMERS");
        printCustomerTable(customerDao.getAllCustomers());
    }

    // UPDATE (logged as CUSTOMER_UPDATED)
    public void editCustomer(User staff) {
        System.out.println("\nEDIT CUSTOMER DETAILS");
        List<Customer> customers = customerDao.getAllCustomers();
        printCustomerTable(customers);
        if (customers.isEmpty()) {
            return;
        }
        while (true) {
            int id = readIntInput("Enter Customer ID to edit (0 to cancel): ");
            if (id == 0) { System.out.println("Edit cancelled."); return; }
            Customer c = customerDao.getById(id);
            if (c == null) { System.out.println("Customer ID " + id + " does not exist. Try again."); continue; }

            System.out.println("Press Enter to keep the current value.");
            System.out.print("Full name [" + c.full_name() + "]: ");
            String name = scanner.nextLine().trim();
            if (name.isEmpty()) name = c.full_name();
            String contact = readContact("Contact number [" + c.contact_number() + "]: ", true);
            if (contact == null) { System.out.println("Edit cancelled."); return; }
            if (contact.isEmpty()) contact = c.contact_number();
            System.out.print("ID proof details [" + (c.id_proof_details() == null ? "none" : c.id_proof_details()) + "]: ");
            String idProof = scanner.nextLine().trim();
            if (idProof.isEmpty()) idProof = c.id_proof_details();

            if (customerDao.updateCustomer(staff.user_id(), id, name, contact, idProof)) {
                System.out.println("Success! Customer #" + id + " updated.");
            } else {
                System.out.println("Update failed. Please try again.");
            }
            return;
        }
    }

    // Borrowing history, outstanding balance and (optionally) payment of unpaid rentals.
    public void searchHistory(User staff) {
        System.out.println("\nSEARCH CUSTOMER BORROWING HISTORY / OVERDUE BALANCE");
        System.out.print("Enter customer name, contact number or ID (0 to cancel): ");
        String keyword = scanner.nextLine().trim();
        if (keyword.isEmpty() || keyword.equals("0")) { System.out.println("Search cancelled."); return; }

        List<Customer> found = customerDao.search(keyword);
        if (found.isEmpty()) { System.out.println("No matching customers found."); return; }
        printCustomerTable(found);

        Customer chosen = found.get(0);
        if (found.size() > 1) {
            while (true) {
                int id = readIntInput("Enter Customer ID to view (0 to cancel): ");
                if (id == 0) { System.out.println("Search cancelled."); return; }
                chosen = found.stream().filter(c -> c.customer_id() == id).findFirst().orElse(null);
                if (chosen != null) break;
                System.out.println("Please choose one of the IDs listed above.");
            }
        }

        System.out.println("\nCustomer #" + chosen.customer_id() + ": " + chosen.full_name()
                + " | Contact: " + chosen.contact_number());
        List<Rental> history = rentalDao.getRentalsByCustomer(chosen.customer_id());
        RentalMenu.printRentalTable(history);
        double outstanding = rentalDao.getOutstandingBalance(chosen.customer_id());
        System.out.printf("Outstanding balance: P%.2f%n", outstanding);

        if (rentalDao.getUnpaidReturnedBalance(chosen.customer_id()) > 0) {
            rentalMenu.settleUnpaid(staff, chosen.customer_id());
        }
    }

    // DELETE: only customers without rentals can be removed.
    public void deleteCustomer(User staff) {
        System.out.println("\nDELETE CUSTOMER");
        List<Customer> customers = customerDao.getAllCustomers();
        printCustomerTable(customers);
        if (customers.isEmpty()) {
            return;
        }
        while (true) {
            int id = readIntInput("Enter Customer ID to delete (0 to cancel): ");
            if (id == 0) { System.out.println("Delete cancelled."); return; }
            Customer c = customerDao.getById(id);
            if (c == null) { System.out.println("Customer ID " + id + " does not exist. Try again."); continue; }
            System.out.print("Delete " + c.full_name() + "? Type YES to confirm: ");
            if (!scanner.nextLine().trim().equalsIgnoreCase("YES")) { System.out.println("Delete cancelled."); return; }
            int result = customerDao.deleteCustomer(staff.user_id(), id);
            if (result == 1) System.out.println("Success! Customer #" + id + " deleted.");
            else if (result == -1) System.out.println("This customer has rental history and cannot be deleted.");
            else System.out.println("Customer not found.");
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

    // 7-15 characters made of digits, spaces, + and -. Returns null on 0; "" when allowBlank and empty.
    private String readContact(String prompt, boolean allowBlank) {
        while (true) {
            System.out.print(prompt);
            String value = scanner.nextLine().trim();
            if (value.equals("0")) return null;
            if (value.isEmpty() && allowBlank) return "";
            if (value.matches("[0-9+\\- ]{7,15}") && value.chars().filter(Character::isDigit).count() >= 7) return value;
            System.out.println("Enter a valid contact number (7-15 digits; spaces, + and - allowed).");
        }
    }

    // ---------------- printing ----------------
    static void printCustomerTable(List<Customer> customers) {
        if (customers == null || customers.isEmpty()) {
            System.out.println("No customers found.");
            return;
        }
        String format = "| %-5s | %-22s | %-15s | %-22s | %-16s |%n";
        String border = "+-------+------------------------+-----------------+------------------------+------------------+";
        System.out.println(border);
        System.out.printf(format, "ID", "Full Name", "Contact", "ID Proof", "Registered");
        System.out.println(border);
        for (Customer c : customers) {
            System.out.printf(format, String.valueOf(c.customer_id()), cut(c.full_name(), 22),
                    cut(c.contact_number(), 15), cut(c.id_proof_details() == null ? "-" : c.id_proof_details(), 22),
                    cut(c.date_registered() == null ? "" : c.date_registered().substring(0, Math.min(16, c.date_registered().length())), 16));
        }
        System.out.println(border);
    }

    private static String cut(String value, int max) {
        if (value == null) return "";
        return value.length() <= max ? value : value.substring(0, max - 1) + "~";
    }
}
