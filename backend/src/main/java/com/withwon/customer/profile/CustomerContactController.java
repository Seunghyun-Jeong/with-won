package com.withwon.customer.profile;

import com.withwon.auth.AuthSessionService;
import com.withwon.domain.customer.Customer;
import com.withwon.domain.customer.CustomerRepository;
import jakarta.transaction.Transactional;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;
import org.springframework.http.HttpStatus;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.*;
import org.springframework.web.server.ResponseStatusException;

@RestController
@RequestMapping("/api/v1/customer/profile")
@PreAuthorize("hasRole('CUSTOMER')")
public class CustomerContactController {
    private final CustomerRepository customers;

    public CustomerContactController(CustomerRepository customers) {
        this.customers = customers;
    }

    @GetMapping
    public Contact profile(Authentication authentication) {
        return Contact.from(customer(authentication));
    }

    @PatchMapping
    @Transactional
    public Contact save(Authentication authentication, @Valid @RequestBody Update update) {
        var customer = customer(authentication);
        customer.updateContact(update.phone(), text(update.email()), text(update.telephone()), text(update.address()));
        return Contact.from(customer);
    }

    private Customer customer(Authentication authentication) {
        var principal = (AuthSessionService.SessionPrincipal) authentication.getPrincipal();
        return customers.findById(principal.userId()).filter(Customer::isActive)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND));
    }

    private static String text(String value) {
        return value == null ? "" : value.trim();
    }

    public record Update(
            @NotBlank @Pattern(regexp = "01[016789]-[0-9]{3,4}-[0-9]{4}") String phone,
            @Email @Size(max = 200) String email,
            @Pattern(regexp = "(0[0-9]{1,3}-[0-9]{3,4}-[0-9]{4})?") String telephone,
            @Size(max = 200) String address) {}

    public record Contact(String phone, String email, String telephone, String address) {
        static Contact from(Customer customer) {
            return new Contact(customer.getPhone(), text(customer.getEmail()), text(customer.getHomeTelephone()), text(customer.getHomeAddress()));
        }
    }
}
