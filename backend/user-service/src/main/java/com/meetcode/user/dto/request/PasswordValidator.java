package com.meetcode.user.dto.request;
import com.meetcode.user.security.PasswordPolicy;
import jakarta.validation.*;
public class PasswordValidator implements ConstraintValidator<ValidPassword, String> {
    @Override public boolean isValid(String value, ConstraintValidatorContext context) {
        return PasswordPolicy.valid(value);
    }
}
