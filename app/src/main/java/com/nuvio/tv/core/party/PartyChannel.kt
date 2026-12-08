package com.nuvio.tv.core.party

import io.github.jan.supabase.realtime.Realtime
import io.github.jan.supabase.realtime.RealtimeChannel
import io.github.jan.supabase.realtime.broadcastFlow
import io.github.jan.supabase.realtime.channel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.yield
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonObject

internal class PartyChannel(
    private val realtime: Realtime,
    private val partyId: String,
    private val memberId: String,
    private val api: PartyApi? = null,
) {
    private var channel: RealtimeChannel? = null
    private var jobs: List<Job> = emptyList()

    /** Lumio : la salle passe par le serveur Lumio (attente longue) au lieu du temps réel Supabase. */
    private val lumio = api?.lumio
    @Volatile private var lumioConnected = false

    val isConnected: Boolean
        get() = if (lumio != null) lumioConnected else channel?.status?.value == RealtimeChannel.Status.SUBSCRIBED

    suspend fun open(
        scope: CoroutineScope,
        onMessage: (String, JsonObject) -> Unit,
        onPresence: (joins: Map<String, JsonObject>, leaves: Map<String, JsonObject>) -> Unit,
        onConnected: (Boolean) -> Unit,
    ) {
        if (lumio != null && api != null) {
            jobs = listOf(scope.launch { lumioLoop(onMessage, onPresence, onConnected) })
            return
        }
        val created = realtime.channel("watch-party:$partyId") {
            isPrivate = true
            broadcast {
                receiveOwnBroadcasts = false
                acknowledgeBroadcasts = false
            }
            presence {
                key = memberId
            }
        }
        channel = created
        jobs = EVENTS.map { event ->
            scope.launch(start = CoroutineStart.UNDISPATCHED) {
                created.broadcastFlow<JsonObject>(event).collect { payload -> onMessage(event, payload) }
            }
        } + scope.launch(start = CoroutineStart.UNDISPATCHED) {
            created.presenceChangeFlow().collect { action ->
                onPresence(action.joins.mapValues { it.value.state }, action.leaves.mapValues { it.value.state })
            }
        } + scope.launch(start = CoroutineStart.UNDISPATCHED) {
            created.status.collect { status -> onConnected(status == RealtimeChannel.Status.SUBSCRIBED) }
        }
        yield()
        created.subscribe(blockUntilSubscribed = false)
    }

    private suspend fun CoroutineScope.lumioLoop(
        onMessage: (String, JsonObject) -> Unit,
        onPresence: (Map<String, JsonObject>, Map<String, JsonObject>) -> Unit,
        onConnected: (Boolean) -> Unit,
    ) {
        val client = lumio ?: return
        val partyApi = api ?: return
        var after = -1L
        var known: Map<String, JsonObject> = emptyMap()
        var failures = 0
        while (isActive) {
            val raw = runCatching { client.partyPoll(partyId, memberId, after) }.getOrNull()
            if (raw == null) {
                if (lumioConnected) { lumioConnected = false; onConnected(false) }
                failures++
                delay((1000L * failures).coerceAtMost(8000L))
                continue
            }
            failures = 0
            if (!lumioConnected) { lumioConnected = true; onConnected(true) }
            val body = runCatching { PartyApi.json.parseToJsonElement(partyApi.lumioIn(raw)).jsonObject }.getOrNull() ?: continue
            (body["seq"] as? kotlinx.serialization.json.JsonPrimitive)?.content?.toLongOrNull()?.let { after = it }
            val now = (body["presence"] as? JsonObject)?.mapValues { (_, v) -> (v as? JsonObject) ?: JsonObject(emptyMap()) } ?: emptyMap()
            val joins = now.filter { (k, v) -> known[k] != v }
            val leaves = known.filterKeys { it !in now }
            known = now
            if (joins.isNotEmpty() || leaves.isNotEmpty()) onPresence(joins, leaves)
            (body["events"] as? kotlinx.serialization.json.JsonArray)?.forEach { e ->
                val obj = e as? JsonObject ?: return@forEach
                val event = (obj["event"] as? kotlinx.serialization.json.JsonPrimitive)?.content ?: return@forEach
                if (event !in EVENTS) return@forEach
                onMessage(event, (obj["payload"] as? JsonObject) ?: JsonObject(emptyMap()))
            }
        }
    }

    suspend fun send(event: String, payload: JsonObject) {
        if (lumio != null && api != null) {
            lumio.partySend(partyId, memberId, event, api.lumioOut(payload.toString()))
            return
        }
        val current = channel ?: return
        if (current.status.value != RealtimeChannel.Status.SUBSCRIBED) return
        current.broadcast(event, payload)
    }

    suspend fun track(payload: JsonObject) {
        if (lumio != null && api != null) {
            lumio.partyTrack(partyId, memberId, api.lumioOut(payload.toString()))
            return
        }
        val current = channel ?: return
        if (current.status.value != RealtimeChannel.Status.SUBSCRIBED) return
        current.track(payload)
    }

    suspend fun close() {
        jobs.forEach { it.cancel() }
        jobs = emptyList()
        lumioConnected = false
        val current = channel ?: return
        channel = null
        runCatching { realtime.removeChannel(current) }
    }

    private companion object {
        val EVENTS = listOf("state", "state_request", "status", "control", "member_joined", "member_left", "ended", "media", "stream")
    }
}
