package com.tinyclass.auth;

import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.core.userdetails.UserDetails;
import org.springframework.security.core.userdetails.UserDetailsPasswordService;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
public class PasswordHashUpgradeService implements UserDetailsPasswordService {
    private final UserAccountRepository users;

    public PasswordHashUpgradeService(UserAccountRepository users) { this.users = users; }

    @Override
    @Transactional
    public UserDetails updatePassword(UserDetails authenticated, String hash) {
        var principal = (UserPrincipal) authenticated;
        var account = users.lockById(principal.id()).orElseThrow(() -> new BadCredentialsException("Invalid credentials"));
        if (!"ACTIVE".equals(account.getStatus()) || account.getCredentialVersion() != principal.credentialVersion()) {
            throw new BadCredentialsException("Invalid credentials");
        }
        // A concurrent successful login may have already upgraded the same credential.
        if (authenticated.getPassword().equals(account.getPasswordHash())) account.rehashPassword(hash);
        return new UserPrincipal(account);
    }
}
