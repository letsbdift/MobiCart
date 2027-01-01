package com.mobicart.data.repository

import android.content.Context
import android.util.Log
import com.google.firebase.firestore.DocumentSnapshot
import com.google.firebase.firestore.FirebaseFirestore
import com.mobicart.BuildConfig
import com.mobicart.MobiCartApp
import com.mobicart.data.local.DemoDatabaseHelper
import com.mobicart.util.AppLogger
import dagger.hilt.android.qualifiers.ApplicationContext
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.tasks.await
import kotlinx.coroutines.withContext
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import javax.inject.Inject
import javax.inject.Singleton

@PublishedApi
internal const val GENERIC_REPO_TAG = "GenericRepository"

data class RepositoryError(
    val collection: String,
    val errorCode: String,
    val diagnosticMessage: String,
    val originalMessage: String,
    val timestamp: Long = System.currentTimeMillis()
)

@Singleton
open class GenericRepository @Inject constructor(
    val firestore: FirebaseFirestore,
    @ApplicationContext val context: Context? = null
) {
    @PublishedApi
    internal val _lastRepositoryError = MutableStateFlow<RepositoryError?>(null)
    val lastRepositoryError = _lastRepositoryError.asStateFlow()

    private val demoDb: DemoDatabaseHelper? by lazy {
        if (BuildConfig.IS_DEMO) {
            val ctx = context ?: MobiCartApp.instance
            DemoDatabaseHelper.getInstance(ctx)
        } else null
    }

    private val demoFlows = ConcurrentHashMap<String, MutableStateFlow<List<Any>>>()
    private val demoClasses = ConcurrentHashMap<String, Class<*>>()
    private val ioScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val demoSeedLock = Any()

    @Suppress("UNCHECKED_CAST")
    private fun <T : Any> getOrCreateDemoFlow(collectionPath: String, clazz: Class<T>): Flow<List<T>> {
        demoClasses[collectionPath] = clazz
        val existing = demoFlows[collectionPath]
        if (existing != null) return existing.asStateFlow() as Flow<List<T>>

        val stateFlow = demoFlows.getOrPut(collectionPath) { MutableStateFlow(emptyList()) }
        ioScope.launch {
            val db = demoDb ?: DemoDatabaseHelper.getInstance(context ?: MobiCartApp.instance)
            synchronized(demoSeedLock) {
                if (!db.isSeeded()) {
                    db.seedDemoData()
                }
            }
            val items = db.getAll(collectionPath, clazz)
            stateFlow.value = items as List<Any>
        }
        return stateFlow.asStateFlow() as Flow<List<T>>
    }

    @Suppress("UNCHECKED_CAST")
    private suspend fun refreshDemoFlow(collectionPath: String) {
        withContext(Dispatchers.IO) {
            val db = demoDb ?: DemoDatabaseHelper.getInstance(context ?: MobiCartApp.instance)
            val clazz = demoClasses[collectionPath] ?: return@withContext
            val flow = demoFlows[collectionPath] ?: return@withContext
            val items = db.getAll(collectionPath, clazz as Class<Any>)
            flow.value = items
        }
    }

    fun clearLastError() {
        _lastRepositoryError.value = null
    }

    open suspend fun clearLocalCache(): Result<Unit> = withContext(Dispatchers.IO) {
        if (BuildConfig.IS_DEMO) {
            val db = demoDb ?: DemoDatabaseHelper.getInstance(context ?: MobiCartApp.instance)
            db.resetDatabase()
            demoClasses.keys.forEach { refreshDemoFlow(it) }
            return@withContext Result.success(Unit)
        }
        return@withContext try {
            context?.cacheDir?.deleteRecursively()
            Result.success(Unit)
        } catch (e: Exception) {
            Result.failure(e)
        }
    }

    inline fun <reified T : Any> getCollection(collectionPath: String): Flow<List<T>> =
        getCollectionFlow(collectionPath, T::class.java)

    fun <T : Any> getCollectionFlow(collectionPath: String, clazz: Class<T>): Flow<List<T>> =
        getCollectionInternal(collectionPath, clazz)

    open fun <T : Any> getCollectionInternal(collectionPath: String, clazz: Class<T>): Flow<List<T>> {
        if (BuildConfig.IS_DEMO) {
            return getOrCreateDemoFlow(collectionPath, clazz)
        }
        return callbackFlow {
            val correlationId = UUID.randomUUID().toString().take(8)
            val listenerRegistration = firestore.collection(collectionPath)
                .addSnapshotListener { snapshot, error ->
                    if (error != null) {
                        val (code, diagnostic) = AppLogger.classifyFirestoreError(error)
                        _lastRepositoryError.value = RepositoryError(
                            collection = collectionPath,
                            errorCode = code,
                            diagnosticMessage = diagnostic,
                            originalMessage = error.message ?: "Unknown Firestore error"
                        )
                        AppLogger.logOp(
                            level = AppLogger.Level.ERROR,
                            tag = GENERIC_REPO_TAG,
                            operation = "getCollectionListener",
                            collection = collectionPath,
                            status = "FAILURE",
                            errorCode = code,
                            correlationId = correlationId,
                            message = "$diagnostic (Raw: ${error.message})",
                            throwable = error
                        )
                        trySend(emptyList())
                        return@addSnapshotListener
                    }

                    if (snapshot != null) {
                        if (_lastRepositoryError.value?.collection == collectionPath) {
                            _lastRepositoryError.value = null
                        }
                        launch(Dispatchers.IO) {
                            val items = snapshot.documents.mapNotNull { doc ->
                                deserializeDocument(doc, clazz)
                            }
                            trySend(items)
                        }
                    }
                }
            awaitClose { listenerRegistration.remove() }
        }
    }

    private fun <T : Any> ensureDocId(instance: T, docId: String): T {
        return try {
            val getter = instance.javaClass.methods.firstOrNull { it.name == "getId" && it.parameterCount == 0 }
            val current = getter?.invoke(instance) as? String
            if (current.isNullOrBlank()) {
                val setter = instance.javaClass.methods.firstOrNull { it.name == "setId" && it.parameterCount == 1 && it.parameterTypes[0] == String::class.java }
                setter?.invoke(instance, docId)
            }
            instance
        } catch (_: Exception) {
            instance
        }
    }

    fun <T : Any> deserializeDocument(doc: DocumentSnapshot, clazz: Class<T>): T? {
        if (!doc.exists()) return null
        try {
            val direct = doc.toObject(clazz)
            if (direct != null) return ensureDocId(direct, doc.id)
        } catch (e: Exception) {
            Log.w(GENERIC_REPO_TAG, "toObject(${clazz.simpleName}) fallback for '${doc.id}': ${e.message}")
        }
        return try {
            ensureDocId(deserializeFromMap(doc.id, doc.data ?: emptyMap(), clazz), doc.id)
        } catch (e: Exception) {
            AppLogger.e(GENERIC_REPO_TAG, "Deserialization failed for doc ${doc.id}", e)
            null
        }
    }

    fun <T : Any> deserializeFromMap(docId: String, data: Map<String, Any?>, clazz: Class<T>): T {
        val constructor = clazz.getDeclaredConstructor()
        constructor.isAccessible = true
        val instance = constructor.newInstance()

        for ((key, rawVal) in data) {
            if (rawVal == null) continue
            val setterName = "set" + key.replaceFirstChar {
                if (it.isLowerCase()) it.titlecase() else it.toString()
            }
            val setter = clazz.methods.firstOrNull {
                it.name.equals(setterName, ignoreCase = true) && it.parameterCount == 1
            }

            if (setter != null) {
                try {
                    val converted = coerceValue(rawVal, setter.parameterTypes[0])
                    if (converted != null) {
                        setter.invoke(instance, converted)
                        continue
                    }
                } catch (_: Exception) {
                }
            }

            try {
                val field = clazz.getDeclaredField(key)
                field.isAccessible = true
                val converted = coerceValue(rawVal, field.type)
                if (converted != null) {
                    field.set(instance, converted)
                }
            } catch (_: Exception) {
            }
        }

        try {
            val idSetter = clazz.methods.firstOrNull {
                it.name.equals("setId", ignoreCase = true) && it.parameterCount == 1
            }
            if (idSetter != null) {
                idSetter.invoke(instance, docId)
            } else {
                val idField = clazz.getDeclaredField("id")
                idField.isAccessible = true
                idField.set(instance, docId)
            }
        } catch (_: Exception) {
        }

        return instance
    }

    private fun coerceValue(value: Any, targetType: Class<*>): Any? {
        if (targetType.isInstance(value)) return value
        return when {
            targetType == Double::class.java || targetType == java.lang.Double::class.java ->
                (value as? Number)?.toDouble() ?: value.toString().toDoubleOrNull()
            targetType == Float::class.java || targetType == java.lang.Float::class.java ->
                (value as? Number)?.toFloat() ?: value.toString().toFloatOrNull()
            targetType == Long::class.java || targetType == java.lang.Long::class.java ->
                (value as? Number)?.toLong() ?: value.toString().toLongOrNull()
            targetType == Int::class.java || targetType == java.lang.Integer::class.java ->
                (value as? Number)?.toInt() ?: value.toString().toIntOrNull()
            targetType == Boolean::class.java || targetType == java.lang.Boolean::class.java -> when (value) {
                is Boolean -> value
                is Number -> value.toInt() != 0
                is String -> value.toBoolean()
                else -> null
            }
            targetType == String::class.java -> value.toString()
            targetType.isAssignableFrom(Map::class.java) && value is Map<*, *> -> value
            targetType.isAssignableFrom(List::class.java) && value is List<*> -> value
            value is Map<*, *> -> {
                try {
                    @Suppress("UNCHECKED_CAST")
                    deserializeFromMap("", value as Map<String, Any?>, targetType)
                } catch (_: Exception) {
                    null
                }
            }
            else -> null
        }
    }

    open suspend fun <T : Any> setDocument(collectionPath: String, id: String, item: T): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (BuildConfig.IS_DEMO) {
                val db = demoDb ?: DemoDatabaseHelper.getInstance(context ?: MobiCartApp.instance)
                db.put(collectionPath, id, item)
                refreshDemoFlow(collectionPath)
                return@withContext Result.success(Unit)
            }
            return@withContext try {
                firestore.collection(collectionPath).document(id).set(item).await()
                Result.success(Unit)
            } catch (e: Exception) {
                val (code, diagnostic) = AppLogger.classifyFirestoreError(e)
                _lastRepositoryError.value = RepositoryError(collectionPath, code, diagnostic, e.message ?: "")
                Result.failure(e)
            }
        }

    open suspend fun <T : Any> addDocument(collectionPath: String, item: T): Result<String> =
        withContext(Dispatchers.IO) {
            if (BuildConfig.IS_DEMO) {
                val db = demoDb ?: DemoDatabaseHelper.getInstance(context ?: MobiCartApp.instance)
                val newId = UUID.randomUUID().toString().take(12)
                try {
                    val setter = item.javaClass.methods.firstOrNull { it.name.equals("setId", ignoreCase = true) }
                    if (setter != null) setter.invoke(item, newId)
                    else {
                        val f = item.javaClass.getDeclaredField("id")
                        f.isAccessible = true
                        f.set(item, newId)
                    }
                } catch (_: Exception) {
                }
                db.put(collectionPath, newId, item)
                refreshDemoFlow(collectionPath)
                return@withContext Result.success(newId)
            }
            return@withContext try {
                val docRef = firestore.collection(collectionPath).add(item).await()
                Result.success(docRef.id)
            } catch (e: Exception) {
                val (code, diagnostic) = AppLogger.classifyFirestoreError(e)
                _lastRepositoryError.value = RepositoryError(collectionPath, code, diagnostic, e.message ?: "")
                Result.failure(e)
            }
        }

    open suspend fun updateDocument(collectionPath: String, id: String, item: Any): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (BuildConfig.IS_DEMO) {
                val db = demoDb ?: DemoDatabaseHelper.getInstance(context ?: MobiCartApp.instance)
                db.put(collectionPath, id, item)
                refreshDemoFlow(collectionPath)
                return@withContext Result.success(Unit)
            }
            return@withContext try {
                firestore.collection(collectionPath).document(id).set(item).await()
                Result.success(Unit)
            } catch (e: Exception) {
                val (code, diagnostic) = AppLogger.classifyFirestoreError(e)
                _lastRepositoryError.value = RepositoryError(collectionPath, code, diagnostic, e.message ?: "")
                Result.failure(e)
            }
        }

    open suspend fun deleteDocument(collectionPath: String, id: String): Result<Unit> =
        withContext(Dispatchers.IO) {
            if (BuildConfig.IS_DEMO) {
                val db = demoDb ?: DemoDatabaseHelper.getInstance(context ?: MobiCartApp.instance)
                db.delete(collectionPath, id)
                refreshDemoFlow(collectionPath)
                return@withContext Result.success(Unit)
            }
            return@withContext try {
                firestore.collection(collectionPath).document(id).delete().await()
                Result.success(Unit)
            } catch (e: Exception) {
                val (code, diagnostic) = AppLogger.classifyFirestoreError(e)
                _lastRepositoryError.value = RepositoryError(collectionPath, code, diagnostic, e.message ?: "")
                Result.failure(e)
            }
        }

    open suspend fun <T : Any> getDocument(collectionPath: String, id: String, clazz: Class<T>): Result<T?> =
        withContext(Dispatchers.IO) {
            if (BuildConfig.IS_DEMO) {
                val db = demoDb ?: DemoDatabaseHelper.getInstance(context ?: MobiCartApp.instance)
                return@withContext Result.success(db.get(collectionPath, id, clazz))
            }
            return@withContext try {
                val doc = firestore.collection(collectionPath).document(id).get().await()
                if (doc.exists()) Result.success(deserializeDocument(doc, clazz)) else Result.success(null)
            } catch (e: Exception) {
                Result.failure(e)
            }
        }
}
