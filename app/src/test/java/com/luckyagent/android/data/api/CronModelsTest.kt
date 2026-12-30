package com.luckyagent.android.data.api

import kotlinx.serialization.encodeToString
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CronModelsTest {
    private val json = Json { explicitNulls = false }

    @Test
    fun createRequestKeepsNaturalScheduleAndDestination() {
        val encoded = json.encodeToString(
            CronCreateRequest(
                name = "早报",
                schedule = "每天 09:00",
                command = "总结昨天的消息",
                metadata = mapOf("session_id" to "session-1", "platform" to "android"),
            ),
        )

        val wire = json.parseToJsonElement(encoded).jsonObject
        // Check the actual POST body. Decoding as CronCreateRequest would restore
        // its Kotlin default and mask a missing field on the wire.
        assertEquals("agent", wire.getValue("mode").jsonPrimitive.content)
        assertEquals("每天 09:00", wire.getValue("schedule").jsonPrimitive.content)
        val metadata = wire.getValue("metadata").jsonObject
        assertEquals("session-1", metadata.getValue("session_id").jsonPrimitive.content)
        assertEquals("android", metadata.getValue("platform").jsonPrimitive.content)
        assertEquals("pause", json.decodeFromString(CronActionRequest.serializer(), "{\"action\":\"pause\"}").action)
    }

    @Test
    fun deviceRegistrationKeepsCapabilityDefaultsAndPendingUsesResultTaskFields() {
        val registration = json.encodeToString(
            CronDeviceRegistration(id = "phone"),
        )
        assertTrue(registration.contains("\"channel\":\"android\""))
        assertTrue(registration.contains("\"notifications_enabled\":true"))
        assertTrue(registration.contains("\"channel_enabled\":true"))

        val pending = json.decodeFromString(
            CronPendingResponse.serializer(),
            """
            {
              "device_id":"phone",
              "items":[{
                "execution":{"id":"exec-1","task_id":"task-1","scheduled_at":"2026-11-27T09:00:00Z","status":"succeeded","result":"done"},
                "task":{"id":"task-1","name":"早报","schedule":"每天09:00","status":"active","next_run_at":"2026-11-28T09:00:00Z","channels":["android"]},
                "delivery":{"id":"delivery-1","execution_id":"exec-1","channel":"android","status":"pending"}
              }]
            }
            """.trimIndent(),
        )
        assertEquals("exec-1", pending.items.single().execution.id)
        assertEquals("2026-11-28T09:00:00Z", pending.items.single().task.nextRunAt)
        assertEquals("exec-1", pending.items.single().delivery.executionId)
    }
}
