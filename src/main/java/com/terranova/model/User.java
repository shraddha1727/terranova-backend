package com.terranova.model;

import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

/** A registered platform user (EV owner or administrator). */
@Document("users")
public class User extends BaseDocument {

    private String name;

    @Indexed(unique = true)
    private String email;

    private String passwordHash;
    private String phone;
    private String vehicleType;

    @Indexed
    private Role role = Role.USER;

    private boolean active = true;

    public boolean isAdmin() {
        return role == Role.ADMIN;
    }

    public String getName() { return name; }
    public void setName(String name) { this.name = name; }
    public String getEmail() { return email; }
    public void setEmail(String email) { this.email = email; }
    public String getPasswordHash() { return passwordHash; }
    public void setPasswordHash(String passwordHash) { this.passwordHash = passwordHash; }
    public String getPhone() { return phone; }
    public void setPhone(String phone) { this.phone = phone; }
    public String getVehicleType() { return vehicleType; }
    public void setVehicleType(String vehicleType) { this.vehicleType = vehicleType; }
    public Role getRole() { return role; }
    public void setRole(Role role) { this.role = role; }
    public boolean isActive() { return active; }
    public void setActive(boolean active) { this.active = active; }
}
