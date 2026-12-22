package ru.family.control.child.network

import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestore
import com.google.firebase.firestore.ListenerRegistration
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.tasks.await
import ru.family.control.core.crypto.SecureStorage
import ru.family.control.core.network.DnsDomainDao
import ru.family.control.core.network.DnsDomainEntity
import ru.family.control.core.network.DnsPolicyDao
import ru.family.control.core.network.DnsPolicyEntity
import java.util.UUID
import javax.inject.Inject
import javax.inject.Singleton

@Singleton
class DnsPolicyRepository @Inject constructor(
    private val firestore: FirebaseFirestore,
    private val auth: FirebaseAuth,
    private val secureStorage: SecureStorage,
    private val policyDao: DnsPolicyDao,
    private val domainDao: DnsDomainDao
) {
    fun observePolicy() = callbackFlow<List<DnsPolicyEntity>> {
        val deviceId = secureStorage.getEncrypted("deviceId")
        var registration: ListenerRegistration? = null
        if (deviceId == null) {
            trySend(emptyList<DnsPolicyEntity>())
        } else {
            registration = firestore.collection("devices").document(deviceId)
                .collection("dnsPolicies")
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        trySend(emptyList<DnsPolicyEntity>())
                        return@addSnapshotListener
                    }
                    val items = snapshot?.documents?.mapNotNull { doc ->
                        val domain = (doc.getString("domain") ?: doc.id)
                            .lowercase().trim().removePrefix("*.")
                        DnsPolicyEntity(
                            domain = domain,
                            mode = doc.getString("mode") ?: "allow",
                            category = doc.getString("category"),
                            updatedAtMillis =
                                doc.getLong("updatedAtMillis") ?: System.currentTimeMillis()
                        )
                    }.orEmpty()
                    trySend(items)
                }
        }
        awaitClose { registration?.remove() }
    }

    suspend fun replacePolicy(items: List<DnsPolicyEntity>) {
        policyDao.clear()
        policyDao.replaceAll(items)
    }

    suspend fun logDomain(domain: String, blocked: Boolean, category: String?) {
        val deviceId = secureStorage.getEncrypted("deviceId") ?: return
        val event = DnsDomainEntity(
            id = UUID.randomUUID().toString(),
            deviceId = deviceId,
            domain = domain,
            blocked = blocked,
            category = category,
            recordedAtMillis = System.currentTimeMillis()
        )
        domainDao.insert(event)
        runCatching {
            val childUid = auth.currentUser?.uid
            firestore.collection("devices").document(deviceId)
                .collection("dnsJournal").document(event.id)
                .set(
                    mapOf(
                        "domain" to domain,
                        "blocked" to blocked,
                        "category" to category,
                        "recordedAtMillis" to event.recordedAtMillis,
                        "childUid" to childUid
                    )
                ).await()
            domainDao.markUploaded(event.id)
        }
    }

    suspend fun retryPending() {
        domainDao.pending().collect { pending ->
            pending.forEach { event ->
                runCatching {
                    firestore.collection("devices").document(event.deviceId)
                        .collection("dnsJournal").document(event.id)
                        .set(
                            mapOf(
                                "domain" to event.domain,
                                "blocked" to event.blocked,
                                "category" to event.category,
                                "recordedAtMillis" to event.recordedAtMillis,
                                "childUid" to auth.currentUser?.uid
                            )
                        ).await()
                    domainDao.markUploaded(event.id)
                }
            }
        }
    }

    suspend fun isBlocked(domain: String): Pair<Boolean, String?> {
        val normalized = domain.lowercase().trimEnd('.')
        val policies = policyDao.all()
        val categoryPolicy = policies.firstOrNull { policy ->
            policy.mode == "block" &&
                (normalized == policy.domain ||
                    normalized.endsWith("." + policy.domain))
        }
        return if (categoryPolicy != null) {
            true to categoryPolicy.category
        } else {
            false to null
        }
    }
}
