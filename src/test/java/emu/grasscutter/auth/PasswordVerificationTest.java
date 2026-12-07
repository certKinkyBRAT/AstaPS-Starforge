package emu.grasscutter.auth;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import at.favre.lib.crypto.bcrypt.BCrypt;
import emu.grasscutter.game.Account;
import org.junit.jupiter.api.Test;

class PasswordVerificationTest {
    @Test
    void rejectsAccountsWithoutAStoredPassword() {
        var account = new Account();
        assertFalse(DefaultAuthenticators.verifyExistingPassword(account, "test-password"));
        account.setPassword("");
        assertFalse(DefaultAuthenticators.verifyExistingPassword(account, "test-password"));
    }

    @Test
    void verifiesStoredPasswordsAndRejectsMissingOrWrongInput() {
        var account = new Account();
        account.setPassword(BCrypt.withDefaults().hashToString(4, "test-password".toCharArray()));
        assertFalse(DefaultAuthenticators.verifyExistingPassword(account, null));
        assertFalse(DefaultAuthenticators.verifyExistingPassword(account, ""));
        assertFalse(DefaultAuthenticators.verifyExistingPassword(account, "wrong-password"));
        assertTrue(DefaultAuthenticators.verifyExistingPassword(account, "test-password"));
    }
}
