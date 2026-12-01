package org.stuvvion.management.adminauth

import java.time.Duration
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertIs
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlinx.coroutines.test.runTest
import org.stuvvion.management.adminauth.application.command.ClientInfo
import org.stuvvion.management.adminauth.application.result.LoginResult
import org.stuvvion.management.adminauth.application.service.AccountService
import org.stuvvion.management.adminauth.application.service.AuthAudit
import org.stuvvion.management.adminauth.application.service.AuthSettings
import org.stuvvion.management.adminauth.application.service.AuthenticationService
import org.stuvvion.management.adminauth.application.service.PasswordRecoveryService
import org.stuvvion.management.adminauth.application.port.output.AuthMailer
import org.stuvvion.management.adminauth.domain.model.AdminUser
import org.stuvvion.management.adminauth.domain.service.OpaqueTokens
import org.stuvvion.management.adminauth.domain.service.Totp
import org.stuvvion.management.shared.domain.exception.ForbiddenOperationException
import org.stuvvion.management.support.PassThroughTx
import org.stuvvion.management.support.RecordingAudit

class AuthenticationFlowTest {
    private val clock = TestClock()
    private val users = FakeUsers()
    private val sessions = FakeSessions(clock)
    private val tokens = FakeTokens()
    private val recovery = FakeRecovery()
    private val hasher = PlainHasher()
    private val cipher = NoopCipher()
    private val rec = RecordingAudit()
    private val audit = AuthAudit(rec)
    private val settings = AuthSettings(maxFailedAttempts = 3, lockDuration = Duration.ofMinutes(15))
    private val client = ClientInfo("10.0.0.1", "test", "cid")
    private val auth = AuthenticationService(users, sessions, tokens, recovery, hasher, cipher, FakeIssuer(), audit, PassThroughTx, clock, settings)
    private val account = AccountService(users, sessions, recovery, hasher, cipher, audit, PassThroughTx, clock, settings)

    private class Mailbox : AuthMailer {
        val resets = mutableListOf<Pair<String, String>>()
        override suspend fun sendPasswordReset(email: String, name: String, token: String) { resets += email to token }
        override suspend fun sendInvitation(email: String, name: String, token: String) {}
    }

    private fun admin(mfaSecret: String? = null, roles: Set<String> = setOf("platform-admin")): AdminUser {
        val now = clock.instant()
        return AdminUser(UUID.randomUUID(), "ana@stuvvion.com", "Ana", hasher.hash("Str0ng-password-1"), true, roles,
            mfaSecret?.let { cipher.encrypt(it) }, mfaSecret?.let { now }, null, 0, null, now, null, now, now).also { users.map[it.id] = it }
    }

    @Test fun `login without MFA issues tokens and audits`() = runTest {
        admin()
        val r = auth.login("  ANA@stuvvion.com ", "Str0ng-password-1", client)
        assertIs<LoginResult.Success>(r)
        assertEquals(1, sessions.map.size)
        assertTrue(rec.records.any { it.action == "auth.login" && it.outcome.name == "SUCCESS" })
    }

    @Test fun `unknown account and wrong password are indistinguishable and audit has no raw email`() = runTest {
        admin()
        assertEquals(LoginResult.Rejected, auth.login("nobody@x.com", "whatever-password", client))
        assertEquals(LoginResult.Rejected, auth.login("ana@stuvvion.com", "bad-password-123", client))
        assertTrue(rec.records.none { r -> r.metadata.values.any { it.contains("@") } })
    }

    @Test fun `account locks after max failures even with the right password`() = runTest {
        admin()
        repeat(3) { auth.login("ana@stuvvion.com", "bad-password-123", client) }
        assertEquals(LoginResult.Rejected, auth.login("ana@stuvvion.com", "Str0ng-password-1", client))
        clock.now = clock.now.plus(Duration.ofMinutes(16))
        assertIs<LoginResult.Success>(auth.login("ana@stuvvion.com", "Str0ng-password-1", client))
    }

    @Test fun `MFA login requires a valid TOTP and a code cannot be replayed`() = runTest {
        val secret = Totp.newSecret()
        admin(secret)
        val ch = (auth.login("ana@stuvvion.com", "Str0ng-password-1", client) as LoginResult.MfaRequired).challengeToken
        assertNull(auth.twoFactorChallenge(ch, "000000", null, client))
        val code = totpNow(secret)
        assertNotNull(auth.twoFactorChallenge(ch, code, null, client))
        // el desafío ya se consumió: no sirve de nuevo
        assertNull(auth.twoFactorChallenge(ch, code, null, client))
    }

    @Test fun `recovery codes work once`() = runTest {
        val secret = Totp.newSecret()
        val u = admin(secret)
        recovery.replaceAll(u.id, listOf(OpaqueTokens.hash("AAAAA-BBBBB")))
        val c1 = (auth.login("ana@stuvvion.com", "Str0ng-password-1", client) as LoginResult.MfaRequired).challengeToken
        assertNotNull(auth.twoFactorChallenge(c1, null, "aaaaa-bbbbb", client))
        val c2 = (auth.login("ana@stuvvion.com", "Str0ng-password-1", client) as LoginResult.MfaRequired).challengeToken
        assertNull(auth.twoFactorChallenge(c2, null, "AAAAA-BBBBB", client))
    }

    @Test fun `refresh rotates and reuse of an old refresh revokes the session`() = runTest {
        admin()
        val first = (auth.login("ana@stuvvion.com", "Str0ng-password-1", client) as LoginResult.Success).tokens
        val second = auth.refresh(first.refreshToken, client)!!
        assertTrue(second.refreshToken != first.refreshToken)
        assertNull(auth.refresh(first.refreshToken, client)) // reutilización → robo presumido
        assertNull(auth.refresh(second.refreshToken, client)) // la sesión quedó revocada
        assertTrue(sessions.map.values.all { it.revokedAt != null })
    }

    @Test fun `logout revokes the session`() = runTest {
        val u = admin()
        auth.login("ana@stuvvion.com", "Str0ng-password-1", client)
        val s = sessions.map.values.first()
        auth.logout(u.id, s.id, client)
        assertFalse(sessions.isActive(s.id, clock.instant()))
    }

    @Test fun `a user cannot revoke another user's session`() = runTest {
        val u = admin()
        auth.login("ana@stuvvion.com", "Str0ng-password-1", client)
        val other = UUID.randomUUID()
        users.map[other] = users.map[u.id]!!.copy(id = other, email = "otro@x.com")
        runCatching { account.revokeSession(other, sessions.map.keys.first(), client) }
        assertTrue(sessions.isActive(sessions.map.keys.first(), clock.instant()))
    }

    @Test fun `enable two-factor needs password and a valid code, then disable`() = runTest {
        val u = admin()
        assertFailsWithForbidden { account.beginTwoFactor(u.id, "wrong-password-xx", client) }
        val setup = account.beginTwoFactor(u.id, "Str0ng-password-1", client)
        val codes = account.confirmTwoFactor(u.id, totpNow(setup.secret), client)
        assertEquals(8, codes.size)
        assertTrue(users.map[u.id]!!.mfaEnabled)
        account.disableTwoFactor(u.id, "Str0ng-password-1", client)
        assertFalse(users.map[u.id]!!.mfaEnabled)
        assertEquals(0, recovery.remaining(u.id))
    }

    @Test fun `password reset is single use, revokes sessions and does not reveal unknown emails`() = runTest {
        val u = admin()
        auth.login("ana@stuvvion.com", "Str0ng-password-1", client)
        val mail = Mailbox()
        val svc = PasswordRecoveryService(users, sessions, tokens, hasher, mail, audit, PassThroughTx, clock, settings)
        svc.forgotPassword("nobody@x.com", client)
        assertTrue(mail.resets.isEmpty())
        svc.forgotPassword("ana@stuvvion.com", client)
        val token = mail.resets.single().second
        svc.resetPassword(token, "Another-Str0ng-pass-2", client)
        assertTrue(sessions.map.values.all { it.revokedAt != null })
        assertEquals("h:Another-Str0ng-pass-2", users.map[u.id]!!.passwordHash)
        runCatching { svc.resetPassword(token, "Third-Str0ng-pass-3", client) }
        assertEquals("h:Another-Str0ng-pass-2", users.map[u.id]!!.passwordHash)
    }

    private fun totpNow(secret: String): String {
        val step = Totp.step(clock.instant().epochSecond)
        return Totp.hotp(Totp.decode(secret)!!, step)
    }

    private suspend fun assertFailsWithForbidden(block: suspend () -> Unit) {
        val r = runCatching { block() }
        assertTrue(r.exceptionOrNull() is ForbiddenOperationException)
    }
}
