package org.stuvvion.management.tenantauth

import java.time.Duration
import java.util.UUID
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue
import kotlin.test.assertFailsWith
import kotlinx.coroutines.test.runTest
import org.stuvvion.management.shared.domain.exception.ConflictException
import org.stuvvion.management.shared.domain.exception.ForbiddenOperationException
import org.stuvvion.management.shared.domain.exception.NotFoundException
import org.stuvvion.management.shared.domain.model.Actor
import org.stuvvion.management.shared.domain.model.ActorType
import org.stuvvion.management.tenantauth.domain.model.TenantRole
import org.stuvvion.management.shared.domain.exception.InvalidInputException
import org.stuvvion.management.support.PassThroughTx
import org.stuvvion.management.support.RecordingAudit
import org.stuvvion.management.tenantauth.application.command.RegisterTenantCommand
import org.stuvvion.management.tenantauth.application.command.TenantClientInfo
import org.stuvvion.management.tenantauth.application.service.PlatformOrganizationMembersService
import org.stuvvion.management.tenantauth.application.service.TenantAccountService
import org.stuvvion.management.tenantauth.application.service.TenantAppAccessService
import org.stuvvion.management.tenantauth.application.service.TenantAuditor
import org.stuvvion.management.tenantauth.application.service.TenantAuthSettings
import org.stuvvion.management.tenantauth.application.service.TenantAuthenticationService
import org.stuvvion.management.tenantauth.application.service.TenantPasswordRecoveryService
import org.stuvvion.management.tenantauth.application.service.TenantRegistrationService
import org.stuvvion.management.tenantauth.domain.service.TenantScopes

class TenantAuthFlowTest {
    private val clock = TenantTestClock()
    private val users = FakeTenantUsers()
    private val sessions = FakeTenantSessions()
    private val tokens = FakeTenantTokens()
    private val hasher = PlainTenantHasher()
    private val issuer = FakeTenantIssuer()
    private val mail = TenantMailbox()
    private val orgs = FakeOrganizations()
    private val subs = FakeSubscriptions()
    private val rec = RecordingAudit()
    private val audit = TenantAuditor(rec)
    private val settings = TenantAuthSettings(maxFailedAttempts = 3, lockDuration = Duration.ofMinutes(15), appLaunchUrls = mapOf("stuvgraph" to "https://cms.example/management/sso", "stuvcommerce" to "https://shop.example/management/sso"))
    private val client = TenantClientInfo("10.0.0.1", "test", "cid")

    private val registration = TenantRegistrationService(users, tokens, hasher, mail, orgs, audit, PassThroughTx, clock, settings)
    private val auth = TenantAuthenticationService(users, sessions, hasher, issuer, orgs, audit, PassThroughTx, clock, settings)
    private val recovery = TenantPasswordRecoveryService(users, sessions, tokens, hasher, mail, audit, PassThroughTx, clock, settings)
    private val account = TenantAccountService(users, sessions, tokens, hasher, mail, orgs, audit, PassThroughTx, clock, settings)
    private val platformMembers = PlatformOrganizationMembersService(users, tokens, sessions, mail, orgs, rec, PassThroughTx, clock, settings)
    private val apps = TenantAppAccessService(users, tokens, FakeApplications(), subs, orgs, audit, PassThroughTx, clock, settings)

    private val pw = "Correct-horse-battery-9"

    private suspend fun registerAndVerify(email: String = "ana@acme.com"): UUID {
        registration.register(RegisterTenantCommand("Acme SA", "Ana", email, pw, true), client)
        assertTrue(registration.verifyEmail(mail.verifications.last().second, client))
        return users.map.values.first { it.email == email }.id
    }

    @Test fun `register creates organization and owner and mails a verification token`() = runTest {
        registration.register(RegisterTenantCommand("Acme SA", "Ana", " ANA@acme.com ", pw, true), client)
        val u = users.map.values.single()
        assertEquals("ana@acme.com", u.email); assertEquals("OWNER", u.role.name); assertFalse(u.emailVerified)
        assertEquals(1, orgs.orgs.size); assertEquals(1, mail.verifications.size)
    }

    @Test fun `registering an existing email is silent and creates nothing`() = runTest {
        registerAndVerify()
        registration.register(RegisterTenantCommand("Otra", "Ana 2", "ana@acme.com", pw, true), client)
        assertEquals(1, users.map.size); assertEquals(1, orgs.orgs.size); assertEquals(1, mail.verifications.size)
    }

    @Test fun `register requires terms and a strong password`() = runTest {
        assertFailsWith<InvalidInputException> { registration.register(RegisterTenantCommand("A", "B", "a@b.com", pw, false), client) }
        assertFailsWith<InvalidInputException> { registration.register(RegisterTenantCommand("A", "B", "a@b.com", "short", true), client) }
        assertTrue(users.map.isEmpty())
    }

    @Test fun `verification token is single use`() = runTest {
        registration.register(RegisterTenantCommand("Acme", "Ana", "ana@acme.com", pw, true), client)
        val t = mail.verifications.last().second
        assertTrue(registration.verifyEmail(t, client)); assertFalse(registration.verifyEmail(t, client))
    }

    @Test fun `unverified customer only gets the profile scope`() = runTest {
        registration.register(RegisterTenantCommand("Acme", "Ana", "ana@acme.com", pw, true), client)
        assertNotNull(auth.login("ana@acme.com", pw, client))
        assertEquals(setOf(TenantScopes.PROFILE), issuer.lastScopes)
    }

    @Test fun `verified owner gets subscribe and launch scopes, never platform ones`() = runTest {
        registerAndVerify()
        assertNotNull(auth.login("ana@acme.com", pw, client))
        assertTrue(TenantScopes.SUBSCRIBE in issuer.lastScopes && TenantScopes.LAUNCH in issuer.lastScopes)
        assertTrue(issuer.lastScopes.none { it.startsWith("organizations:") || it.endsWith(":platform") || it == "billing:write" })
    }

    @Test fun `wrong password locks the account after max attempts`() = runTest {
        registerAndVerify()
        repeat(3) { assertNull(auth.login("ana@acme.com", "bad-password-xyz", client)) }
        assertNull(auth.login("ana@acme.com", pw, client)) // bloqueada aunque la clave sea correcta
        clock.now = clock.now.plus(Duration.ofMinutes(16))
        assertNotNull(auth.login("ana@acme.com", pw, client))
    }

    @Test fun `login for unknown account and suspended organization is rejected`() = runTest {
        assertNull(auth.login("nobody@acme.com", pw, client))
        registerAndVerify()
        val org = orgs.orgs.values.single(); orgs.orgs[org.id] = org.copy(active = false)
        assertNull(auth.login("ana@acme.com", pw, client))
    }

    @Test fun `refresh rotates and reuse of an old refresh token revokes the session`() = runTest {
        registerAndVerify()
        val first = auth.login("ana@acme.com", pw, client)!!
        val second = auth.refresh(first.refreshToken, client)
        assertNotNull(second)
        assertNull(auth.refresh(first.refreshToken, client)) // reutilización
        assertNull(auth.refresh(second.refreshToken, client)) // la sesión quedó revocada
        assertTrue(sessions.map.values.all { it.revokedAt != null })
    }

    @Test fun `logout revokes the session`() = runTest {
        val id = registerAndVerify()
        auth.login("ana@acme.com", pw, client)!!
        val sid = sessions.map.keys.single()
        auth.logout(id, sid, client)
        assertFalse(sessions.isActive(sid, clock.instant()))
    }

    @Test fun `password reset sets a new password verifies the email and revokes sessions`() = runTest {
        registration.register(RegisterTenantCommand("Acme", "Ana", "ana@acme.com", pw, true), client)
        auth.login("ana@acme.com", pw, client)!!
        recovery.forgotPassword("ana@acme.com", client)
        recovery.resetPassword(mail.resets.single().second, "Another-strong-pass-7", client)
        assertTrue(users.map.values.single().emailVerified)
        assertTrue(sessions.map.values.all { it.revokedAt != null })
        assertNull(auth.login("ana@acme.com", pw, client)); assertNotNull(auth.login("ana@acme.com", "Another-strong-pass-7", client))
    }

    @Test fun `forgot password for unknown email sends nothing`() = runTest {
        recovery.forgotPassword("ghost@acme.com", client)
        assertTrue(mail.resets.isEmpty())
    }

    @Test fun `only a verified owner invites members and invited member sets password via the invite link`() = runTest {
        val owner = registerAndVerify()
        account.invite(owner, "bob@acme.com", "Bob", client)
        assertEquals("MEMBER", users.map.values.first { it.email == "bob@acme.com" }.role.name)
        recovery.resetPassword(mail.invitations.single().second, "Bobs-very-strong-pass-3", client)
        assertNotNull(auth.login("bob@acme.com", "Bobs-very-strong-pass-3", client))
        val bob = users.map.values.first { it.email == "bob@acme.com" }
        assertFailsWith<ForbiddenOperationException> { account.invite(bob.id, "eve@acme.com", "Eve", client) }
        assertFalse(TenantScopes.SUBSCRIBE in TenantScopes.forUser(bob.role, true))
    }

    @Test fun `platform admin invites the owner of a hand-created organization, who sets a password and can subscribe and launch`() = runTest {
        val org = orgs.createForCustomer("Stuvvion", "admin:1", null)
        val admin = Actor("admin-1", ActorType.PLATFORM_USER)
        val owner = platformMembers.invite(org.id, " Admin@Stuvvion.com ", "Stuvvion Admin", TenantRole.OWNER, admin, "cid")
        assertEquals("admin@stuvvion.com", owner.email)
        assertTrue(owner.invitationPending)
        assertEquals(1, mail.invitations.size)
        assertEquals("tenant.member.invited_by_platform", rec.records.last().action)
        assertEquals("admin-1", rec.records.last().actor.id)
        recovery.resetPassword(mail.invitations.single().second, "Owner-very-strong-pass-7", client)
        val user = users.map.values.single { it.email == "admin@stuvvion.com" }
        assertEquals(TenantRole.OWNER, user.role)
        assertTrue(user.emailVerified)
        assertNotNull(auth.login("admin@stuvvion.com", "Owner-very-strong-pass-7", client))
        assertTrue(TenantScopes.LAUNCH in TenantScopes.forUser(user.role, true))
        apps.subscribe(user.id, "stuvgraph", UUID.randomUUID(), client)
        assertTrue(apps.launch(user.id, "stuvgraph", client).launchUrl.startsWith("https://cms.example/management/sso?code="))
        assertEquals(listOf("admin@stuvvion.com"), platformMembers.list(org.id).map { it.email })
    }

    @Test fun `platform admin moves an owner to another email and the old access stops working`() = runTest {
        val id = registerAndVerify()
        val org = users.map.getValue(id).organizationId
        val actor = Actor("admin-1", ActorType.PLATFORM_USER)
        auth.login("ana@acme.com", pw, client)

        assertFailsWith<NotFoundException> { platformMembers.changeEmail(UUID.randomUUID(), id, "new@acme.com", actor, null) }
        val moved = platformMembers.changeEmail(org, id, " New@acme.com ", actor, null)

        assertEquals("new@acme.com", moved.email); assertTrue(moved.invitationPending); assertFalse(moved.emailVerified)
        assertNull(users.map.getValue(id).passwordHash)
        assertTrue(sessions.map.values.all { it.revokedAt != null })
        assertEquals("new@acme.com", mail.invitations.last().first)
        assertFailsWith<InvalidInputException> { platformMembers.changeEmail(org, id, "new@acme.com", actor, null) }
    }

    @Test fun `platform invite rejects duplicates, unknown or inactive organizations and bad input`() = runTest {
        val org = orgs.createForCustomer("Acme", "admin:1", null)
        val admin = Actor("admin-1", ActorType.PLATFORM_USER)
        platformMembers.invite(org.id, "ana@acme.com", "Ana", TenantRole.OWNER, admin, null)
        assertFailsWith<ConflictException> { platformMembers.invite(org.id, "ana@acme.com", "Ana", TenantRole.MEMBER, admin, null) }
        assertFailsWith<NotFoundException> { platformMembers.invite(UUID.randomUUID(), "x@acme.com", "X", TenantRole.OWNER, admin, null) }
        assertFailsWith<NotFoundException> { platformMembers.list(UUID.randomUUID()) }
        assertFailsWith<InvalidInputException> { platformMembers.invite(org.id, "not-an-email", "X", TenantRole.OWNER, admin, null) }
        orgs.orgs[org.id] = org.copy(active = false)
        assertFailsWith<ConflictException> { platformMembers.invite(org.id, "bob@acme.com", "Bob", TenantRole.MEMBER, admin, null) }
    }

    @Test fun `shared sign-in gives each app its own session and never rotates the cookie token`() = runTest {
        registerAndVerify()
        val first = auth.login("ana@acme.com", pw, client)!!
        val user = users.map.values.single()
        val sid = sessions.map.values.first { it.userId == user.id }.id
        val sso = auth.openSso(user.id, sid, client)!!
        // Two apps trade the same cookie for sessions of their own.
        val manager = auth.exchangeSso(sso, client)!!
        val studio = auth.exchangeSso(sso, client)!!
        assertTrue(manager.refreshToken != studio.refreshToken)
        // One app rotating its refresh token does not affect the other app nor the cookie.
        val rotated = auth.refresh(manager.refreshToken, client)!!
        assertNotNull(auth.refresh(studio.refreshToken, client))
        assertNotNull(auth.exchangeSso(sso, client))
        assertTrue(rotated.refreshToken != manager.refreshToken)
        assertEquals(first.expiresInSeconds, manager.expiresInSeconds)
        assertTrue(rec.records.any { it.action == "tenant.sso.exchanged" })
    }

    @Test fun `sso token rejects unknown tokens, closed sessions, disabled users and suspended organizations`() = runTest {
        registerAndVerify()
        auth.login("ana@acme.com", pw, client)!!
        val user = users.map.values.single()
        val sid = sessions.map.values.first().id
        assertNull(auth.exchangeSso("not-a-token", client))
        assertNull(auth.openSso(user.id, UUID.randomUUID(), client)) // caller's session is not active
        val sso = auth.openSso(user.id, sid, client)!!
        auth.closeSso("not-a-token", client) // unknown token: ignored
        assertNotNull(auth.exchangeSso(sso, client))
        auth.closeSso(sso, client)
        assertNull(auth.exchangeSso(sso, client))
        val sso2 = auth.openSso(user.id, sid, client)!!
        clock.now = clock.now.plus(Duration.ofDays(8)) // beyond the refresh TTL
        assertNull(auth.exchangeSso(sso2, client))
        clock.now = clock.now.minus(Duration.ofDays(8))
        users.map[user.id] = user.copy(enabled = false)
        assertNull(auth.exchangeSso(sso2, client))
        users.map[user.id] = user
        val org = orgs.orgs.values.single(); orgs.orgs[org.id] = org.copy(active = false)
        assertNull(auth.exchangeSso(sso2, client))
    }

    @Test fun `subscribe is per app and launch needs an active subscription of THAT app`() = runTest {
        val owner = registerAndVerify()
        assertFailsWith<ForbiddenOperationException> { apps.launch(owner, "stuvgraph", client) } // sin suscripción
        apps.subscribe(owner, "stuvgraph", UUID.randomUUID(), client)
        val grant = apps.launch(owner, "stuvgraph", client)
        assertTrue(grant.launchUrl.startsWith("https://cms.example/management/sso?code="))
        assertFailsWith<ForbiddenOperationException> { apps.launch(owner, "stuvcommerce", client) } // otra app, no contratada
    }

    @Test fun `owner changes plan now or at period end, and only with a live subscription`() = runTest {
        val owner = registerAndVerify()
        val v1 = UUID.randomUUID(); val v2 = UUID.randomUUID(); val v3 = UUID.randomUUID()
        assertFailsWith<org.stuvvion.management.shared.domain.exception.NotFoundException> { apps.changePlan(owner, "stuvgraph", v2, false, client) } // sin suscripción
        apps.subscribe(owner, "stuvgraph", v1, client)
        assertEquals(v2, apps.changePlan(owner, "stuvgraph", v2, true, client).subscription?.planVersionId)
        assertEquals(v3, apps.changePlan(owner, "stuvgraph", v3, false, client).subscription?.pendingPlanVersionId)
    }

    @Test fun `sso code is single use, short lived and bound to one app`() = runTest {
        val owner = registerAndVerify()
        apps.subscribe(owner, "stuvgraph", UUID.randomUUID(), client)
        val code = apps.launch(owner, "stuvgraph", client).launchUrl.substringAfter("code=")
        assertNull(apps.validateLaunch("stuvcommerce", code, client)) // otra app no puede canjearlo
        // el intento fallido consumió el código (un solo uso): hay que pedir otro
        val code2 = apps.launch(owner, "stuvgraph", client).launchUrl.substringAfter("code=")
        val id = assertNotNull(apps.validateLaunch("stuvgraph", code2, client))
        assertEquals("stuvgraph", id.appKey); assertEquals("OWNER", id.role); assertEquals("ana@acme.com", id.email)
        assertNull(apps.validateLaunch("stuvgraph", code2, client)) // reutilización
        val code3 = apps.launch(owner, "stuvgraph", client).launchUrl.substringAfter("code=")
        clock.now = clock.now.plus(Duration.ofSeconds(61))
        assertNull(apps.validateLaunch("stuvgraph", code3, client)) // vencido
    }

    @Test fun `launch echoes a valid state and rejects a malformed one`() = runTest {
        val owner = registerAndVerify()
        apps.subscribe(owner, "stuvgraph", UUID.randomUUID(), client)
        assertTrue(apps.launch(owner, "stuvgraph", client, "abcdEFGH12345678").launchUrl.endsWith("&state=abcdEFGH12345678"))
        assertFailsWith<InvalidInputException> { apps.launch(owner, "stuvgraph", client, "bad state&x=1") }
    }

    @Test fun `audit never contains passwords or raw tokens`() = runTest {
        registerAndVerify(); auth.login("ana@acme.com", "bad-password-xyz", client)
        val dump = rec.records.joinToString { it.toString() }
        assertFalse(dump.contains(pw)); assertFalse(dump.contains("bad-password-xyz")); assertFalse(dump.contains(mail.verifications.first().second))
    }
}
