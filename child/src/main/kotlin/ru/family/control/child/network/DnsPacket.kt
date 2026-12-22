package ru.family.control.child.network

import java.nio.ByteBuffer

object DnsPacket {
    data class DnsRequest(
        val originalIpPacket: ByteArray,
        val srcAddress: ByteArray,
        val dstAddress: ByteArray,
        val srcPort: Int,
        val dstPort: Int,
        val dnsBytes: ByteArray,
        val domain: String
    )

    fun parseIPv4Udp(packet: ByteArray, length: Int): DnsRequest? {
        if (length < 28 || packet[0].toInt().shr(4) != 4) return null
        val ihl = (packet[0].toInt() and 0x0f) * 4
        val protocol = packet[9].toInt() and 0xff
        if (protocol != 17 || length < ihl + 8) return null
        val srcAddress = packet.copyOfRange(12, 16)
        val dstAddress = packet.copyOfRange(16, 20)
        val srcPort = ((packet[ihl].toInt() and 0xff) shl 8) or
            (packet[ihl + 1].toInt() and 0xff)
        val dstPort = ((packet[ihl + 2].toInt() and 0xff) shl 8) or
            (packet[ihl + 3].toInt() and 0xff)
        val udpLength = ((packet[ihl + 4].toInt() and 0xff) shl 8) or
            (packet[ihl + 5].toInt() and 0xff)
        if (dstPort != 53 || udpLength < 12) return null
        val dnsOffset = ihl + 8
        val dnsLength = minOf(udpLength - 8, length - dnsOffset)
        val dnsBytes = packet.copyOfRange(dnsOffset, dnsOffset + dnsLength)
        val domain = parseDomainName(dnsBytes) ?: return null
        return DnsRequest(
            originalIpPacket = packet.copyOf(length),
            srcAddress = srcAddress,
            dstAddress = dstAddress,
            srcPort = srcPort,
            dstPort = dstPort,
            dnsBytes = dnsBytes,
            domain = domain
        )
    }

    fun parseDomainName(dnsPacket: ByteArray): String? {
        if (dnsPacket.size < 12) return null
        val flags = ((dnsPacket[2].toInt() and 0xff) shl 8) or
            (dnsPacket[3].toInt() and 0xff)
        if (flags and 0x8000 != 0) return null
        val qdCount = ((dnsPacket[4].toInt() and 0xff) shl 8) or
            (dnsPacket[5].toInt() and 0xff)
        if (qdCount < 1) return null
        val labels = mutableListOf<String>()
        var pos = 12
        while (pos < dnsPacket.size) {
            val len = dnsPacket[pos].toInt() and 0xff
            if (len == 0) break
            if (len > 63 || pos + 1 + len > dnsPacket.size) return null
            labels += dnsPacket.copyOfRange(pos + 1, pos + 1 + len)
                .toString(Charsets.US_ASCII)
            pos += 1 + len
        }
        if (labels.isEmpty()) return null
        return labels.joinToString(".").lowercase()
    }

    fun buildBlockedResponse(request: DnsRequest): ByteArray {
        val dns = request.dnsBytes.copyOf()
        dns[2] = (dns[2].toInt() or 0x80).toByte()
        dns[3] = (dns[3].toInt() or 0x03).toByte()
        return buildUdpPacket(
            srcAddress = request.dstAddress,
            dstAddress = request.srcAddress,
            srcPort = request.dstPort,
            dstPort = request.srcPort,
            payload = dns
        )
    }

    fun buildForwardedResponse(request: DnsRequest, dnsResponse: ByteArray): ByteArray =
        buildUdpPacket(
            srcAddress = request.dstAddress,
            dstAddress = request.srcAddress,
            srcPort = request.dstPort,
            dstPort = request.srcPort,
            payload = dnsResponse
        )

    private fun buildUdpPacket(
        srcAddress: ByteArray,
        dstAddress: ByteArray,
        srcPort: Int,
        dstPort: Int,
        payload: ByteArray
    ): ByteArray {
        val udpLength = 8 + payload.size
        val udp = ByteArray(udpLength)
        writeShort(udp, 0, srcPort)
        writeShort(udp, 2, dstPort)
        writeShort(udp, 4, udpLength)
        System.arraycopy(payload, 0, udp, 8, payload.size)

        val ip = ByteArray(20 + udpLength)
        ip[0] = 0x45
        writeShort(ip, 2, ip.size)
        ip[8] = 64
        ip[9] = 17
        System.arraycopy(srcAddress, 0, ip, 12, 4)
        System.arraycopy(dstAddress, 0, ip, 16, 4)
        writeShort(ip, 10, internetChecksum(ip, 0, 20))
        System.arraycopy(udp, 0, ip, 20, udpLength)
        writeShort(ip, 20 + 6, 0)
        writeShort(ip, 20 + 6, udpChecksum(ip, 20, udpLength, srcAddress, dstAddress))
        return ip
    }

    private fun writeShort(bytes: ByteArray, offset: Int, value: Int) {
        bytes[offset] = (value shr 8).toByte()
        bytes[offset + 1] = value.toByte()
    }

    private fun internetChecksum(
        bytes: ByteArray,
        offset: Int,
        length: Int
    ): Int {
        var sum = 0
        var pos = offset
        val end = offset + length
        while (pos + 1 < end) {
            sum += ((bytes[pos].toInt() and 0xff) shl 8) or
                (bytes[pos + 1].toInt() and 0xff)
            pos += 2
        }
        if (pos < end) sum += (bytes[pos].toInt() and 0xff) shl 8
        while (sum shr 16 != 0) sum = (sum and 0xffff) + (sum shr 16)
        return sum.inv() and 0xffff
    }

    private fun udpChecksum(
        ip: ByteArray,
        udpOffset: Int,
        udpLength: Int,
        srcAddress: ByteArray,
        dstAddress: ByteArray
    ): Int {
        val pseudo = ByteArray(12 + udpLength)
        System.arraycopy(srcAddress, 0, pseudo, 0, 4)
        System.arraycopy(dstAddress, 0, pseudo, 4, 4)
        pseudo[9] = 17
        writeShort(pseudo, 10, udpLength)
        System.arraycopy(ip, udpOffset, pseudo, 12, udpLength)
        return internetChecksum(pseudo, 0, pseudo.size)
    }
}
