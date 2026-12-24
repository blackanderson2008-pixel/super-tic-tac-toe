package com.jchuang1977.supertictactoe.online.transport

import java.io.ByteArrayOutputStream

data class MqttWill(
    val topic: String,
    val payload: String,
    val qos: Int = 1,
    val retain: Boolean = true,
)

sealed interface MqttPacket {
    data class ConnAck(val sessionPresent: Boolean, val returnCode: Int) : MqttPacket
    data class Publish(
        val topic: String,
        val payload: String,
        val qos: Int,
        val retain: Boolean,
        val packetId: Int?,
    ) : MqttPacket
    data class PubAck(val packetId: Int) : MqttPacket
    data class SubAck(val packetId: Int, val returnCodes: List<Int>) : MqttPacket
    data class UnsubAck(val packetId: Int) : MqttPacket
    data object PingResp : MqttPacket
}

data class DecodedFrame(
    val packet: MqttPacket?,
    val bytesConsumed: Int,
)

/**
 * Pure Kotlin OASIS MQTT 3.1.1 binary packet encoder & decoder for WebSocket transport.
 */
object MqttPacketCodec {

    private const val TYPE_CONNECT = 1
    private const val TYPE_CONNACK = 2
    private const val TYPE_PUBLISH = 3
    private const val TYPE_PUBACK = 4
    private const val TYPE_SUBSCRIBE = 8
    private const val TYPE_SUBACK = 9
    private const val TYPE_UNSUBSCRIBE = 10
    private const val TYPE_UNSUBACK = 11
    private const val TYPE_PINGREQ = 12
    private const val TYPE_PINGRESP = 13
    private const val TYPE_DISCONNECT = 14

    fun encodeConnect(
        clientId: String,
        keepAliveSeconds: Int = OnlineLineConfig.KEEP_ALIVE_SECONDS,
        cleanSession: Boolean = true,
        will: MqttWill? = null,
    ): ByteArray {
        val body = ByteArrayOutputStream()
        // Protocol Name "MQTT" + Level 4 (3.1.1)
        writeUtf8(body, "MQTT")
        body.write(4)

        var flags = 0
        if (cleanSession) flags = flags or 0x02
        if (will != null) {
            flags = flags or 0x04
            flags = flags or ((will.qos and 0x03) shl 3)
            if (will.retain) flags = flags or 0x20
        }
        body.write(flags)
        writeU16(body, keepAliveSeconds)

        writeUtf8(body, clientId)
        if (will != null) {
            writeUtf8(body, will.topic)
            val payloadBytes = will.payload.toByteArray(Charsets.UTF_8)
            writeU16(body, payloadBytes.size)
            body.write(payloadBytes)
        }

        return wrapFixedHeader(TYPE_CONNECT shl 4, body.toByteArray())
    }

    fun encodeSubscribe(packetId: Int, topics: List<Pair<String, Int>>): ByteArray {
        val body = ByteArrayOutputStream()
        writeU16(body, packetId)
        for ((topic, qos) in topics) {
            writeUtf8(body, topic)
            body.write(qos and 0x03)
        }
        // SUBSCRIBE fixed header flags MUST be 0010 (0x02)
        return wrapFixedHeader((TYPE_SUBSCRIBE shl 4) or 0x02, body.toByteArray())
    }

    fun encodeUnsubscribe(packetId: Int, topics: List<String>): ByteArray {
        val body = ByteArrayOutputStream()
        writeU16(body, packetId)
        for (topic in topics) {
            writeUtf8(body, topic)
        }
        // UNSUBSCRIBE fixed header flags MUST be 0010 (0x02)
        return wrapFixedHeader((TYPE_UNSUBSCRIBE shl 4) or 0x02, body.toByteArray())
    }

    fun encodePublish(
        topic: String,
        payload: String,
        qos: Int = 1,
        retain: Boolean = false,
        packetId: Int? = null,
    ): ByteArray {
        val body = ByteArrayOutputStream()
        writeUtf8(body, topic)
        if (qos > 0) {
            requireNotNull(packetId) { "QoS > 0 PUBLISH requires a packetId" }
            writeU16(body, packetId)
        }
        body.write(payload.toByteArray(Charsets.UTF_8))

        val flags = ((qos and 0x03) shl 1) or (if (retain) 0x01 else 0x00)
        return wrapFixedHeader((TYPE_PUBLISH shl 4) or flags, body.toByteArray())
    }

    fun encodePubAck(packetId: Int): ByteArray {
        val body = byteArrayOf(((packetId ushr 8) and 0xFF).toByte(), (packetId and 0xFF).toByte())
        return wrapFixedHeader(TYPE_PUBACK shl 4, body)
    }

    fun encodePingReq(): ByteArray = byteArrayOf((TYPE_PINGREQ shl 4).toByte(), 0)

    fun encodeDisconnect(): ByteArray = byteArrayOf((TYPE_DISCONNECT shl 4).toByte(), 0)

    /**
     * Attempts to decode one complete MQTT packet starting at [offset] in [buffer].
     * Returns null if more bytes are needed.
     */
    fun decodeNext(buffer: ByteArray, offset: Int = 0, length: Int = buffer.size - offset): DecodedFrame? {
        if (length < 2) return null
        val header = buffer[offset].toInt() and 0xFF
        val packetType = header ushr 4
        val flags = header and 0x0F

        // Decode variable-length Remaining Length
        var multiplier = 1
        var remainingLength = 0
        var pos = offset + 1
        var encodedByte: Int
        do {
            if (pos >= offset + length) return null
            encodedByte = buffer[pos++].toInt() and 0xFF
            remainingLength += (encodedByte and 0x7F) * multiplier
            multiplier *= 128
            if (multiplier > 128 * 128 * 128 * 128) {
                throw IllegalArgumentException("Malformed MQTT remaining length")
            }
        } while ((encodedByte and 0x80) != 0)

        val totalPacketBytes = (pos - offset) + remainingLength
        if (length < totalPacketBytes) return null

        val payloadStart = pos
        val payloadEnd = pos + remainingLength

        val packet: MqttPacket? = when (packetType) {
            TYPE_CONNACK -> {
                if (remainingLength < 2) null else {
                    val sessionPresent = (buffer[payloadStart].toInt() and 0x01) != 0
                    val returnCode = buffer[payloadStart + 1].toInt() and 0xFF
                    MqttPacket.ConnAck(sessionPresent, returnCode)
                }
            }

            TYPE_PUBLISH -> {
                val qos = (flags ushr 1) and 0x03
                val retain = (flags and 0x01) != 0
                var cursor = payloadStart
                val topicLen = readU16(buffer, cursor)
                cursor += 2
                val topic = String(buffer, cursor, topicLen, Charsets.UTF_8)
                cursor += topicLen
                val pktId = if (qos > 0) {
                    val id = readU16(buffer, cursor)
                    cursor += 2
                    id
                } else {
                    null
                }
                val messageLen = (payloadEnd - cursor).coerceAtLeast(0)
                val payload = String(buffer, cursor, messageLen, Charsets.UTF_8)
                MqttPacket.Publish(topic, payload, qos, retain, pktId)
            }

            TYPE_PUBACK -> {
                if (remainingLength < 2) null else MqttPacket.PubAck(readU16(buffer, payloadStart))
            }

            TYPE_SUBACK -> {
                if (remainingLength < 2) null else {
                    val pktId = readU16(buffer, payloadStart)
                    val codes = (payloadStart + 2 until payloadEnd).map { buffer[it].toInt() and 0xFF }
                    MqttPacket.SubAck(pktId, codes)
                }
            }

            TYPE_UNSUBACK -> {
                if (remainingLength < 2) null else MqttPacket.UnsubAck(readU16(buffer, payloadStart))
            }

            TYPE_PINGRESP -> MqttPacket.PingResp
            else -> null
        }

        return DecodedFrame(packet = packet, bytesConsumed = totalPacketBytes)
    }

    private fun wrapFixedHeader(firstByte: Int, body: ByteArray): ByteArray {
        val out = ByteArrayOutputStream(body.size + 5)
        out.write(firstByte)
        var x = body.size
        do {
            var digit = x and 0x7F
            x = x ushr 7
            if (x > 0) digit = digit or 0x80
            out.write(digit)
        } while (x > 0)
        out.write(body)
        return out.toByteArray()
    }

    private fun writeUtf8(out: ByteArrayOutputStream, text: String) {
        val bytes = text.toByteArray(Charsets.UTF_8)
        writeU16(out, bytes.size)
        out.write(bytes)
    }

    private fun writeU16(out: ByteArrayOutputStream, value: Int) {
        out.write((value ushr 8) and 0xFF)
        out.write(value and 0xFF)
    }

    private fun readU16(buf: ByteArray, offset: Int): Int =
        ((buf[offset].toInt() and 0xFF) shl 8) or (buf[offset + 1].toInt() and 0xFF)
}
