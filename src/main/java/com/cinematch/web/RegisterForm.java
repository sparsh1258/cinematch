package com.cinematch.web;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Backing object for the sign-up form. Spring binds the form fields to these setters and
 * {@code @Valid} checks the annotations; errors are shown next to each field by the template.
 */
public class RegisterForm {

    @NotBlank(message = "Choose a username")
    @Size(min = 3, max = 40, message = "3 to 40 characters")
    @Pattern(regexp = "[A-Za-z0-9_.-]*", message = "Letters, digits, dot, dash and underscore only")
    private String username = "";

    @Size(max = 60, message = "At most 60 characters")
    private String displayName = "";

    @NotBlank(message = "Choose a password")
    @Size(min = 6, max = 100, message = "At least 6 characters")
    private String password = "";

    @NotBlank(message = "Repeat the password")
    private String confirmPassword = "";

    public String getUsername() { return username; }
    public void setUsername(String username) { this.username = username; }
    public String getDisplayName() { return displayName; }
    public void setDisplayName(String displayName) { this.displayName = displayName; }
    public String getPassword() { return password; }
    public void setPassword(String password) { this.password = password; }
    public String getConfirmPassword() { return confirmPassword; }
    public void setConfirmPassword(String confirmPassword) { this.confirmPassword = confirmPassword; }
}
