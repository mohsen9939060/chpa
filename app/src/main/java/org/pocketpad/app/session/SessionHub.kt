package org.pocketpad.app.session

import android.content.Context
import java.io.IOException
import java.net.InetSocketAddress
import java.net.Proxy
import java.net.Socket
import org.pocketpad.app.contacts.ContactEvents
import org.pocketpad.app.contacts.ContactRules
import org.pocketpad.app.contacts.ContactTrust
import org.pocketpad.app.contacts.Signer
import org.pocketpad.app.data.AddContactResult
import org.pocketpad.app.data.AppData
import org.pocketpad.app.data.ContactRepository
import org.pocketpad.app.data.RoomIdentityStore
import org.pocketpad.app.identity.IdentityService
import org.pocketpad.app.identity.TinkEd25519
import org.pocketpad.app.noise.TinkNoiseDh
import org.pocketpad.app.onion.OnionManager
import org.pocketpad.app.security.AppLock
import org.pocketpad.app.tor.TorManager
import org.pocketpad.app.tor.TorPhase

/**
 * Connects the session protocol to the app: answers incoming connections on the onion service, creates
 * invitations, adds people with an invitation and checks contacts. Everything that needs the identity or the
 * contact list runs inside [AppLock.withDataKey], so it only works while the app is unlocked.
 */
class SessionHub private constructor(context: Context) {

    private val app = context.applicationContext
    private val lock get() = AppLock.get(app)
    private val data get() = AppData.get(app)
    private val onions get() = OnionManager.get(app)
    private val tor get() = TorManager.get(app)

    // ---------------- incoming ----------------

    /** Handles one connection that Tor forwarded to the local listener. Silence is the answer to anything not valid. */
    fun handleIncoming(socket: Socket) {
        socket.soTimeout = INCOMING_TIMEOUT_MS
        val onion = onions.currentOnion() ?: return
        withIdentity<Unit>(onion) { me, repo ->
            val known = object : KnownContacts {
                override fun find(identityKey: ByteArray): KnownContact? =
                    repo.findByIdentity(identityKey)?.let { KnownContact(it.identityKey, it.noiseStatic, it.trust) }
            }
            val result = SessionHandshake.accept(
                socket.getInputStream(), socket.getOutputStream(), me, TinkNoiseDh, TinkEd25519,
                decide = { hello, peerNoise ->
                    SessionPolicy.decide(
                        hello, peerNoise, me.identityKey, me.noise.publicKey,
                        SessionState.invites, known, System.currentTimeMillis(),
                    )
                },
                commit = { decision, peer -> apply(decision, peer, repo) },
            )
            if (result is ServerResult.Served) {
                // Messages over this session come with the chat code; until then the keys are dropped.
                result.transport.destroy()
                if (result.decision !is Decision.SelfTest) ContactEvents.notifyChanged()
            }
        }
    }

    private fun apply(decision: Decision, peer: PeerInfo, repo: ContactRepository): Boolean = try {
        when (decision) {
            is Decision.NewContact ->
                repo.add(
                    decision.name, decision.identityKey, decision.onion, decision.noiseStatic,
                    ContactTrust.UNVERIFIED, System.currentTimeMillis(),
                ) is AddContactResult.Added
            is Decision.KnownContactOk ->
                if (decision.pinNoiseStatic) repo.pinNoiseStatic(decision.identityKey, peer.noiseStatic) else true
            Decision.SelfTest -> true
            Decision.Reject -> false
        }
    } catch (e: Exception) {
        false
    }

    // ---------------- actions of the user ----------------

    fun createInvite(rawName: String): InviteResult {
        val name = ContactRules.cleanName(rawName) ?: return InviteResult.BadName
        val onion = onions.currentOnion() ?: return InviteResult.NeedReachable
        val result = withIdentity<InviteResult>(onion) { me, _ ->
            val secret = SessionState.invites.create(name, System.currentTimeMillis())
            if (secret == null) {
                InviteResult.TooMany
            } else {
                val text = InviteCodec.encode(Invite(me.identityKey, me.noise.publicKey, onion, secret))
                secret.fill(0)
                InviteResult.Created(text, InviteBook.TTL_MS / 60_000L)
            }
        }
        return result ?: InviteResult.Locked
    }

    fun addByInvite(text: String, rawName: String): AddResult {
        val invite = InviteCodec.decode(text) ?: return AddResult.InvalidInvite
        val name = ContactRules.cleanName(rawName) ?: return AddResult.BadName
        if (tor.state.value.phase != TorPhase.CONNECTED) return AddResult.NeedTor
        val myOnion = onions.currentOnion() ?: return AddResult.NeedReachable
        val result = withIdentity<AddResult>(myOnion) { me, repo ->
            if (invite.identityKey.contentEquals(me.identityKey)) {
                AddResult.InvalidInvite
            } else if (repo.findByIdentity(invite.identityKey) != null) {
                AddResult.AlreadyContact
            } else {
                val target = ClientTarget(invite.onion, invite.noiseStatic, invite.identityKey)
                when (val reply = dial(target, me, HelloKind.INVITE, invite.secret)) {
                    is ClientResult.Accepted -> {
                        reply.transport.destroy()
                        // The key came from the invitation shown in person, so the new contact starts as compared.
                        val added = repo.add(
                            name, invite.identityKey, invite.onion, invite.noiseStatic,
                            ContactTrust.VERIFIED, System.currentTimeMillis(),
                        )
                        if (added is AddContactResult.Added) {
                            ContactEvents.notifyChanged()
                            AddResult.Added
                        } else {
                            AddResult.StorageError
                        }
                    }
                    ClientResult.NoAnswer -> AddResult.NoAnswer
                    is ClientResult.Failed -> AddResult.Failed
                }
            }
        }
        return result ?: AddResult.Locked
    }

    fun check(contactId: Long): CheckResult {
        if (tor.state.value.phase != TorPhase.CONNECTED) return CheckResult.NeedTor
        val myOnion = onions.currentOnion() ?: return CheckResult.NeedReachable
        val result = withIdentity<CheckResult>(myOnion) { me, repo ->
            val contact = repo.findById(contactId)
            val noise = contact?.noiseStatic
            if (contact == null || noise == null) {
                CheckResult.NoKey
            } else {
                when (val reply = dial(ClientTarget(contact.onion, noise, contact.identityKey), me, HelloKind.HELLO, null)) {
                    is ClientResult.Accepted -> {
                        reply.transport.destroy()
                        CheckResult.Reachable
                    }
                    ClientResult.NoAnswer -> CheckResult.NoAnswer
                    is ClientResult.Failed -> CheckResult.Failed
                }
            }
        }
        return result ?: CheckResult.Locked
    }

    /** "Test: connect to myself": a real session from our own identity to our own address through Tor. */
    fun selfTest(): Boolean {
        val onion = onions.currentOnion() ?: return false
        val result = withIdentity<Boolean>(onion) { me, _ ->
            val reply = dial(ClientTarget(onion, me.noise.publicKey, me.identityKey), me, HelloKind.HELLO, null)
            if (reply is ClientResult.Accepted) reply.transport.destroy()
            reply is ClientResult.Accepted
        }
        return result ?: false
    }

    // ---------------- helpers ----------------

    /** Opens a connection to an onion address through Tor and runs the initiator side of the handshake. */
    private fun dial(target: ClientTarget, me: LocalIdentity, kind: HelloKind, secret: ByteArray?): ClientResult = try {
        val proxy = Proxy(Proxy.Type.SOCKS, InetSocketAddress("127.0.0.1", TorManager.SOCKS_PORT))
        Socket(proxy).use { socket ->
            socket.soTimeout = READ_TIMEOUT_MS
            // An unresolved address makes Tor resolve the onion name, so nothing is looked up on this phone.
            socket.connect(InetSocketAddress.createUnresolved("${target.onion}.onion", OnionManager.ONION_PORT), CONNECT_TIMEOUT_MS)
            SessionHandshake.connect(
                socket.getInputStream(), socket.getOutputStream(), me, target, kind, secret, TinkNoiseDh, TinkEd25519,
            )
        }
    } catch (e: IOException) {
        ClientResult.NoAnswer
    }

    /**
     * Builds who we are (identity key, chat key, signer) and the contact list from the encrypted database and runs
     * [block]. Returns null when the app is locked. The chat key is wiped afterwards.
     */
    private fun <T> withIdentity(onion: String, block: (LocalIdentity, ContactRepository) -> T): T? =
        lock.withDataKey { key ->
            val db = data.open(key)
            val service = IdentityService(TinkEd25519, RoomIdentityStore(db.identityDao()))
            val identity = service.ensure(key)
            val noise = service.noiseStatic(key, TinkNoiseDh)
            try {
                val me = LocalIdentity(identity.publicKey, noise, onion, Signer { message -> service.sign(key, message) })
                block(me, ContactRepository(db.contactDao()))
            } finally {
                noise.privateKey.fill(0)
            }
        }

    companion object {
        private const val INCOMING_TIMEOUT_MS = 20_000
        private const val READ_TIMEOUT_MS = 60_000
        private const val CONNECT_TIMEOUT_MS = 90_000

        @Volatile
        private var instance: SessionHub? = null

        fun get(context: Context): SessionHub =
            instance ?: synchronized(this) {
                instance ?: SessionHub(context.applicationContext).also { instance = it }
            }
    }
}
