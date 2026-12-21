package com.rayx.webrtc

import android.content.Context
import com.google.firebase.FirebaseApp
import com.google.firebase.FirebaseOptions
import com.google.firebase.appcheck.FirebaseAppCheck
import com.google.firebase.appcheck.playintegrity.PlayIntegrityAppCheckProviderFactory
import com.google.firebase.auth.FirebaseAuth
import com.rayx.BuildConfig
import com.google.firebase.database.DataSnapshot
import com.google.firebase.database.DatabaseError
import com.google.firebase.database.FirebaseDatabase
import com.google.firebase.database.ServerValue
import com.google.firebase.database.ChildEventListener
import com.google.firebase.database.ValueEventListener
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import org.webrtc.IceCandidate
import org.webrtc.SessionDescription

/**
 * Firebase is used only for short-lived SDP/ICE signaling. File names and file bytes
 * must never be written here. Configure the Firebase project before using this class.
 */
class SignalingClient(context: Context) {
    private val app = run {
        check(
            BuildConfig.FIREBASE_API_KEY.isNotBlank() &&
            BuildConfig.FIREBASE_APP_ID.isNotBlank() &&
            BuildConfig.FIREBASE_PROJECT_ID.isNotBlank() &&
            BuildConfig.FIREBASE_DATABASE_URL.startsWith("https://", ignoreCase = true)
        ) { "Firebase is not configured. Add the four FIREBASE_* repository secrets and rebuild NEXORA." }
        FirebaseApp.getApps(context).firstOrNull()
            ?: FirebaseApp.initializeApp(context.applicationContext, FirebaseOptions.Builder()
                .setApiKey(BuildConfig.FIREBASE_API_KEY)
                .setApplicationId(BuildConfig.FIREBASE_APP_ID)
                .setProjectId(BuildConfig.FIREBASE_PROJECT_ID)
                .setDatabaseUrl(BuildConfig.FIREBASE_DATABASE_URL)
                .build())
            ?: throw IllegalStateException("Firebase initialization failed.")
    }
    // Install App Check before creating Auth or Realtime Database clients.
    // Debug APKs skip attestation so feature-branch testing keeps working while
    // Firebase enforcement is disabled. Signed release APKs use Play Integrity.
    private val appCheckInstalled = run {
        if (!BuildConfig.DEBUG) {
            FirebaseAppCheck.getInstance(app).installAppCheckProviderFactory(
                PlayIntegrityAppCheckProviderFactory.getInstance()
            )
        }
        true
    }
    private val auth = FirebaseAuth.getInstance(app)
    private val database = FirebaseDatabase.getInstance(app, BuildConfig.FIREBASE_DATABASE_URL)
    enum class Side(val outgoingCandidates: String, val incomingCandidates: String) {
        SENDER("senderCandidates", "receiverCandidates"),
        RECEIVER("receiverCandidates", "senderCandidates")
    }

    suspend fun authenticate() = withContext(Dispatchers.IO) {
        if (auth.currentUser == null) auth.signInAnonymously().await()
        check(auth.currentUser != null) { "Firebase anonymous sign-in failed" }
    }

    suspend fun createRoom(code: String): Long = withContext(Dispatchers.IO) {
        require(PairingCode.isValid(code)) { "Invalid pairing code" }
        authenticate()
        val createdAt = System.currentTimeMillis()
        room(code).child("createdAt").setValue(ServerValue.TIMESTAMP).await()
        createdAt
    }

    suspend fun requireLiveRoom(code: String): Long = withContext(Dispatchers.IO) {
        require(PairingCode.isValid(code)) { "Invalid pairing code" }
        authenticate()
        val snapshot = room(code).get().await()
        val createdAt = snapshot.child("createdAt").getValue(Long::class.java) ?: 0L
        check(!PairingCode.isExpired(createdAt)) { "Pairing code has expired" }
        createdAt
    }

    suspend fun claimRoom(code: String): Long = withContext(Dispatchers.IO) {
        val createdAt = requireLiveRoom(code)
        room(code).child("receiverClaim").child("claimedAt").setValue(ServerValue.TIMESTAMP).await()
        createdAt
    }

    suspend fun publishDescription(code: String, side: Side, description: SessionDescription) =
        withContext(Dispatchers.IO) {
            requireLiveRoom(code)
            val key = if (side == Side.SENDER) "offer" else "answer"
            room(code).child(key).setValue(
                mapOf("type" to description.type.canonicalForm(), "sdp" to description.description)
            ).await()
        }

    suspend fun publishCandidate(code: String, side: Side, candidate: IceCandidate) =
        withContext(Dispatchers.IO) {
            requireLiveRoom(code)
            room(code).child(side.outgoingCandidates).push().setValue(
                mapOf(
                    "sdpMid" to candidate.sdpMid,
                    "sdpMLineIndex" to candidate.sdpMLineIndex,
                    "sdp" to candidate.sdp
                )
            ).await()
        }

    fun observeDescription(
        code: String,
        key: String,
        onDescription: (SessionDescription) -> Unit,
        onError: (String) -> Unit
    ): AutoCloseable {
        require(PairingCode.isValid(code) && (key == "offer" || key == "answer"))
        val ref = room(code).child(key)
        val listener = object : ValueEventListener {
            override fun onDataChange(snapshot: DataSnapshot) {
                val type = snapshot.child("type").getValue(String::class.java) ?: return
                val sdp = snapshot.child("sdp").getValue(String::class.java) ?: return
                val parsed = when (type.lowercase()) {
                    "offer" -> SessionDescription.Type.OFFER
                    "answer" -> SessionDescription.Type.ANSWER
                    else -> return
                }
                onDescription(SessionDescription(parsed, sdp))
            }
            override fun onCancelled(error: DatabaseError) { onError(error.message) }
        }
        ref.addValueEventListener(listener)
        return AutoCloseable { ref.removeEventListener(listener) }
    }

    fun observeCandidates(
        code: String,
        side: Side,
        onCandidate: (IceCandidate) -> Unit,
        onError: (String) -> Unit
    ): AutoCloseable {
        require(PairingCode.isValid(code))
        val ref = room(code).child(side.incomingCandidates)
        val listener = object : ChildEventListener {
            override fun onChildAdded(snapshot: DataSnapshot, previousChildName: String?) {
                val mid = snapshot.child("sdpMid").getValue(String::class.java) ?: return
                val index = snapshot.child("sdpMLineIndex").getValue(Int::class.java) ?: return
                val sdp = snapshot.child("sdp").getValue(String::class.java) ?: return
                onCandidate(IceCandidate(mid, index, sdp))
            }
            override fun onChildChanged(snapshot: DataSnapshot, previousChildName: String?) = Unit
            override fun onChildRemoved(snapshot: DataSnapshot) = Unit
            override fun onChildMoved(snapshot: DataSnapshot, previousChildName: String?) = Unit
            override fun onCancelled(error: DatabaseError) { onError(error.message) }
        }
        ref.addChildEventListener(listener)
        return AutoCloseable { ref.removeEventListener(listener) }
    }

    suspend fun deleteRoom(code: String) = withContext(Dispatchers.IO) {
        require(PairingCode.isValid(code))
        authenticate()
        room(code).removeValue().await()
    }

    private fun room(code: String) = database.reference.child("rooms").child(code)
}
