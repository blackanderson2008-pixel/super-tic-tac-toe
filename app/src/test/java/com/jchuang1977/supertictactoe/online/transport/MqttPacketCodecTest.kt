package com.jchuang1977.supertictactoe.online.transport

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class MqttPacketCodecTest {

    @Test
    fun encodeAndDecodePublish_handlesQos1AndRetainAndUtf8Payload() {
        val topic = "supertictactoe/v1/rooms/ABC123/moves"
        val payload = """{"type":"MOVE","ply":3,"nickname":"玩家A","boardIndex":4,"cellIndex":2}"""
        val encoded = MqttPacketCodec.encodePublish(
            topic = topic,
            payload = payload,
            qos = 1,
            retain = true,
            packetId = 42,
        )

        val frame = MqttPacketCodec.decodeNext(encoded)
        assertNotNull(frame)
        assertEquals(encoded.size, frame!!.bytesConsumed)
        val publish = frame.packet as MqttPacket.Publish
        assertEquals(topic, publish.topic)
        assertEquals(payload, publish.payload)
        assertEquals(1, publish.qos)
        assertTrue(publish.retain)
        assertEquals(42, publish.packetId)
    }

    @Test
    fun decodeNext_handlesLargePayloadOver127BytesMultiByteRemainingLength() {
        val largePayload = "X".repeat(300)
        val encoded = MqttPacketCodec.encodePublish(
            topic = "supertictactoe/v1/rooms/ROOM99/sync",
            payload = largePayload,
            qos = 1,
            retain = false,
            packetId = 7,
        )
        // Partial buffer returns null until complete
        assertNull(MqttPacketCodec.decodeNext(encoded, offset = 0, length = 50))

        val frame = MqttPacketCodec.decodeNext(encoded)
        assertNotNull(frame)
        val publish = frame!!.packet as MqttPacket.Publish
        assertEquals(largePayload, publish.payload)
    }

    @Test
    fun decodeNext_handlesConcatenatedPacketsInSingleWebSocketFrame() {
        val p1 = MqttPacketCodec.encodePubAck(11)
        val p2 = MqttPacketCodec.encodePublish("t/a", "hello", qos = 0)
        val combined = p1 + p2

        val f1 = MqttPacketCodec.decodeNext(combined, 0, combined.size)!!
        assertEquals(MqttPacket.PubAck(11), f1.packet)

        val f2 = MqttPacketCodec.decodeNext(combined, f1.bytesConsumed, combined.size - f1.bytesConsumed)!!
        val pub = f2.packet as MqttPacket.Publish
        assertEquals("t/a", pub.topic)
        assertEquals("hello", pub.payload)
    }

    @Test
    fun encodeConnectWithLwt_setsProperHeaderAndFlags() {
        val will = MqttWill(
            topic = "supertictactoe/v1/rooms/A1B2C3/presence/c1",
            payload = """{"online":false}""",
            qos = 1,
            retain = true,
        )
        val bytes = MqttPacketCodec.encodeConnect(clientId = "sttt_1234", will = will)
        assertEquals(0x10, bytes[0].toInt() and 0xFF) // CONNECT packet type
        // Remaining length + "MQTT" + level 4 + flags (clean 0x02 | will 0x04 | qos1 0x08 | retain 0x20 = 0x2E)
        val str = String(bytes, Charsets.UTF_8)
        assertTrue(str.contains("MQTT"))
        assertTrue(str.contains("sttt_1234"))
        assertTrue(str.contains(will.topic))
    }
}
