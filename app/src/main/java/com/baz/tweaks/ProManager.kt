package com.baz.tweaks

import com.google.firebase.auth.FirebaseUser
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import com.google.firebase.firestore.SetOptions
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.random.Random

data class ProStatus(
    val isPro: Boolean = false,
    val planLabel: String = "FREE PLAN",
    val expiryText: String = "No Active Pro Key",
    val redeemedKey: String = "None"
)

object ProManager {

    const val ADMIN_EMAIL = "gorilagaming18@gmail.com"

    private val db: FirebaseFirestore
        get() = FirebaseFirestore.getInstance()

    fun isAdmin(user: FirebaseUser?): Boolean {
        val email = user?.email ?: return false
        return email.equals(ADMIN_EMAIL, ignoreCase = true)
    }

    fun observeProStatus(user: FirebaseUser, onUpdate: (ProStatus) -> Unit): ListenerRegistration {
        if (isAdmin(user)) {
            onUpdate(
                ProStatus(
                    isPro = true,
                    planLabel = "ADMIN PRO • LIFETIME",
                    expiryText = "Lifetime (Never Expires)",
                    redeemedKey = "ADMIN ACCESS"
                )
            )
        }

        val userRef = db.collection("users").document(user.uid)

        val initData = mapOf(
            "email" to (user.email ?: ""),
            "lastSeen" to System.currentTimeMillis()
        )
        userRef.set(initData, SetOptions.merge())

        return userRef.addSnapshotListener { snapshot, _ ->
            if (isAdmin(user)) {
                onUpdate(
                    ProStatus(
                        isPro = true,
                        planLabel = "ADMIN PRO • LIFETIME",
                        expiryText = "Lifetime (Never Expires)",
                        redeemedKey = "ADMIN ACCESS"
                    )
                )
                return@addSnapshotListener
            }

            if (snapshot != null && snapshot.exists()) {
                val plan = snapshot.getString("plan") ?: "FREE"
                val expiresAt = snapshot.getLong("expiresAt") ?: 0L
                val key = snapshot.getString("redeemedKey") ?: "None"
                val now = System.currentTimeMillis()
                val sdf = SimpleDateFormat("dd MMM yyyy, hh:mm a", Locale.getDefault())

                if (plan == "PRO") {
                    if (expiresAt == 0L) {
                        onUpdate(
                            ProStatus(
                                isPro = true,
                                planLabel = "PRO • LIFETIME",
                                expiryText = "Lifetime (Never Expires)",
                                redeemedKey = key
                            )
                        )
                    } else if (expiresAt > now) {
                        val dateStr = sdf.format(Date(expiresAt))
                        onUpdate(
                            ProStatus(
                                isPro = true,
                                planLabel = "PRO • Valid till ${SimpleDateFormat("dd MMM yyyy", Locale.getDefault()).format(Date(expiresAt))}",
                                expiryText = dateStr,
                                redeemedKey = key
                            )
                        )
                    } else {
                        val dateStr = sdf.format(Date(expiresAt))
                        onUpdate(
                            ProStatus(
                                isPro = false,
                                planLabel = "PRO EXPIRED • FREE",
                                expiryText = "Expired on $dateStr",
                                redeemedKey = key
                            )
                        )
                    }
                } else {
                    onUpdate(ProStatus())
                }
            } else {
                onUpdate(ProStatus())
            }
        }
    }

    fun redeemKey(user: FirebaseUser, rawKey: String, onResult: (Boolean, String) -> Unit) {
        val code = rawKey.trim().uppercase()
        if (code.length < 5) {
            onResult(false, "Valid key enter karein (jaise BAZ-XXXX-XXXX).")
            return
        }

        val keyRef = db.collection("keys").document(code)
        val userRef = db.collection("users").document(user.uid)

        db.runTransaction { transaction ->
            val keyDoc = transaction.get(keyRef)
            if (!keyDoc.exists()) {
                throw IllegalStateException("Invalid Key! Yeh key exist nahi karti.")
            }

            val alreadyUsed = keyDoc.getBoolean("used") ?: false
            if (alreadyUsed) {
                throw IllegalStateException("Yeh key pehle hi use ho chuki hai!")
            }

            val durationDays = keyDoc.getLong("durationDays") ?: 0L
            val now = System.currentTimeMillis()
            val expiresAt = if (durationDays <= 0L) {
                0L
            } else {
                now + durationDays * 24L * 60L * 60L * 1000L
            }

            transaction.update(
                keyRef,
                mapOf(
                    "used" to true,
                    "usedBy" to (user.email ?: user.uid),
                    "usedAt" to now
                )
            )

            transaction.set(
                userRef,
                mapOf(
                    "email" to (user.email ?: ""),
                    "plan" to "PRO",
                    "expiresAt" to expiresAt,
                    "redeemedKey" to code,
                    "upgradedAt" to now
                ),
                SetOptions.merge()
            )

            durationDays
        }.addOnSuccessListener { days ->
            val label = if (days <= 0L) "Lifetime" else "$days Days"
            onResult(true, "PRO Unlocked ($label)! Enjoy Tweaks Baz Pro.")
        }.addOnFailureListener { e ->
            onResult(false, e.message ?: "Redeem failed! Internet check karein.")
        }
    }

    fun generateKey(durationDays: Long, onResult: (Boolean, String) -> Unit) {
        val chars = "ABCDEFGHJKLMNPQRSTUVWXYZ23456789"
        fun block() = (1..4).map { chars[Random.nextInt(chars.length)] }.joinToString("")
        val code = "BAZ-${block()}-${block()}"

        val data = mapOf(
            "used" to false,
            "usedBy" to "",
            "durationDays" to durationDays,
            "createdAt" to System.currentTimeMillis()
        )

        db.collection("keys").document(code).set(data)
            .addOnSuccessListener {
                onResult(true, code)
            }
            .addOnFailureListener { e ->
                onResult(false, "Error: ${e.message}")
            }
    }
}
