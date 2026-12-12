package com.example.data

import android.util.Log
import com.google.firebase.auth.FirebaseAuth
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.CopyOnWriteArrayList

enum class OperationType(val value: String) {
    CREATE("create"),
    UPDATE("update"),
    DELETE("delete"),
    LIST("list"),
    GET("get"),
    WRITE("write"),
}

data class DiagnosticEvent(
    val timestampMillis: Long,
    val operation: String,
    val path: String,
    val message: String
)

object DiagnosticLogStore {
    private val _events = CopyOnWriteArrayList<DiagnosticEvent>()
    val events: List<DiagnosticEvent> get() = _events.toList()

    fun record(operation: String, path: String, message: String) {
        _events.add(0, DiagnosticEvent(System.currentTimeMillis(), operation, path, message))
        while (_events.size > 40) {
            _events.removeAt(_events.lastIndex)
        }
    }

    fun clear() {
        _events.clear()
    }
}

fun handleFirestoreError(exception: Throwable, operationType: OperationType, path: String?): String {
    val causes = generateSequence(exception) { it.cause }
    val rootError = causes.firstOrNull { it is FirebaseFirestoreException }
        ?: causes.firstOrNull { it !is CancellationException }
        ?: exception

    val auth = FirebaseAuth.getInstance()
    val currentUser = auth.currentUser

    val providerInfoList = currentUser?.providerData?.map { provider ->
        JSONObject().apply {
            put("providerId", provider.providerId)
            put("email", provider.email)
        }
    } ?: emptyList()

    val authInfoJson = JSONObject().apply {
        put("userId", currentUser?.uid)
        put("email", currentUser?.email)
        put("emailVerified", currentUser?.isEmailVerified)
        put("tenantId", currentUser?.tenantId)
        put("providerInfo", JSONArray(providerInfoList))
    }

    val errorInfoJson = JSONObject().apply {
        put("error", rootError.message ?: rootError.toString())
        put("operationType", operationType.value)
        put("path", path)
        put("authInfo", authInfoJson)
    }

    val jsonString = errorInfoJson.toString()
    Log.e("FirestoreError", "Firestore Error: $jsonString")
    DiagnosticLogStore.record(
        operation = operationType.value,
        path = path ?: "unknown",
        message = rootError.message ?: rootError.toString()
    )
    return jsonString
}
