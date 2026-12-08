package com.withwon.domain.customer;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.LocalDate;

@Entity
@Table(name = "customers")
public class Customer {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "bank_customer_key", nullable = false, unique = true, length = 100)
    private String bankCustomerKey;

    @Column(name = "login_id", nullable = false, unique = true, length = 80)
    private String loginId;

    @Column(name = "password_hash", nullable = false, length = 255)
    private String passwordHash;

    @Column(nullable = false, length = 100)
    private String name;

    @Column(nullable = false, length = 20)
    private String phone;

    @Column(name = "birth_date")
    private LocalDate birthDate;

    @Column(length = 200)
    private String email;

    @Column(name = "home_telephone", length = 20)
    private String homeTelephone;

    @Column(name = "home_address", length = 200)
    private String homeAddress;

    @Column(nullable = false)
    private boolean active;

    protected Customer() {
    }

    public Customer(String bankCustomerKey, String loginId, String passwordHash,
                    String name, String phone, boolean active) {
        this.bankCustomerKey = bankCustomerKey;
        this.loginId = loginId;
        this.passwordHash = passwordHash;
        this.name = name;
        this.phone = phone;
        this.active = active;
    }

    public Long getId() {
        return id;
    }

    public String getLoginId() {
        return loginId;
    }

    public String getPasswordHash() {
        return passwordHash;
    }

    public String getName() {
        return name;
    }

    public String getPhone() {
        return phone;
    }

    public LocalDate getBirthDate() {
        return birthDate;
    }

    public void updateBirthDate(LocalDate birthDate) {
        this.birthDate = birthDate;
    }

    public String getEmail() { return email; }
    public String getHomeTelephone() { return homeTelephone; }
    public String getHomeAddress() { return homeAddress; }

    public void updateContact(String phone, String email, String telephone, String address) {
        this.phone = phone;
        this.email = email;
        this.homeTelephone = telephone;
        this.homeAddress = address;
    }

    public boolean isActive() {
        return active;
    }
}
