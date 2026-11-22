package com.louay.storepos.licensing

import java.math.BigInteger
import java.security.MessageDigest

/**
 * Ed25519 signature VERIFICATION only, pure Kotlin/JVM (RFC 8032 §5.1),
 * no external dependencies: field arithmetic on [BigInteger], SHA-512
 * from [MessageDigest]. Used to check developer-signed activation
 * tokens ([SignedToken]); the app never signs anything and holds no
 * private key material of any kind.
 *
 * The check is the RFC's cofactorless verification equation
 * [S]B = R + [H(R ‖ A ‖ M)]A, with canonical decoding: non-canonical
 * field encodings (y ≥ q), unrecoverable points and S ≥ L are all
 * rejected before the equation is evaluated.
 */
object Ed25519 {

    /** Field prime q = 2^255 − 19. */
    private val Q: BigInteger = BigInteger.TWO.pow(255).subtract(BigInteger.valueOf(19))

    /** Group order L = 2^252 + 27742317777372353535851937790883648493. */
    private val L: BigInteger =
        BigInteger.TWO.pow(252).add(BigInteger("27742317777372353535851937790883648493"))

    /** Curve constant d = −121665/121666 (mod q), for −x² + y² = 1 + d·x²y². */
    private val D: BigInteger = BigInteger.valueOf(-121665L)
        .multiply(BigInteger.valueOf(121666L).modInverse(Q)).mod(Q)

    /** I = 2^((q−1)/4) (mod q) — a square root of −1, used in point recovery. */
    private val I: BigInteger =
        BigInteger.TWO.modPow(Q.subtract(BigInteger.ONE).divide(BigInteger.valueOf(4)), Q)

    /** Extended twisted-Edwards point: affine x = X/Z, y = Y/Z, T = XY/Z. */
    private class Point(val x: BigInteger, val y: BigInteger, val z: BigInteger, val t: BigInteger)

    private val IDENTITY = Point(BigInteger.ZERO, BigInteger.ONE, BigInteger.ONE, BigInteger.ZERO)

    /** The base point B, via its canonical encoding 0x58 0x66…0x66. */
    private val BASE: Point = decodePoint(
        ByteArray(32) { i -> if (i == 0) 0x58.toByte() else 0x66.toByte() }
    ) ?: error("base point must decode")

    private fun add(p: Point, q: Point): Point {
        val a = p.y.subtract(p.x).multiply(q.y.subtract(q.x)).mod(Q)
        val b = p.y.add(p.x).multiply(q.y.add(q.x)).mod(Q)
        val c = D.multiply(p.t).multiply(q.t).multiply(BigInteger.TWO).mod(Q)
        val d = p.z.multiply(q.z).multiply(BigInteger.TWO).mod(Q)
        val e = b.subtract(a)
        val f = d.subtract(c)
        val g = d.add(c)
        val h = b.add(a)
        return Point(e.multiply(f).mod(Q), g.multiply(h).mod(Q), f.multiply(g).mod(Q), e.multiply(h).mod(Q))
    }

    private fun double(p: Point): Point {
        val a = p.x.multiply(p.x).mod(Q)
        val b = p.y.multiply(p.y).mod(Q)
        val c = p.z.multiply(p.z).multiply(BigInteger.TWO).mod(Q)
        val d = a.negate()
        val e = p.x.add(p.y).multiply(p.x.add(p.y)).subtract(a).subtract(b)
        val g = d.add(b)
        val f = g.subtract(c)
        val h = d.subtract(b)
        return Point(e.multiply(f).mod(Q), g.multiply(h).mod(Q), f.multiply(g).mod(Q), e.multiply(h).mod(Q))
    }

    /** [s]P by double-and-add over the scalar's bits, MSB first. */
    private fun scalarMultiply(p: Point, s: BigInteger): Point {
        var result = IDENTITY
        var i = s.bitLength() - 1
        while (i >= 0) {
            result = double(result)
            if (s.testBit(i)) result = add(result, p)
            i--
        }
        return result
    }

    /**
     * Recovers x for a given y on the curve, choosing the root whose low
     * bit equals [sign]; null when no root exists (not a curve point).
     */
    private fun recoverX(y: BigInteger, sign: Boolean): BigInteger? {
        val ySquared = y.multiply(y).mod(Q)
        val xx = ySquared.subtract(BigInteger.ONE)
            .multiply(D.multiply(ySquared).add(BigInteger.ONE).modInverse(Q)).mod(Q)
        var x = xx.modPow(Q.add(BigInteger.valueOf(3)).divide(BigInteger.valueOf(8)), Q)
        if (x.multiply(x).mod(Q) != xx) x = x.multiply(I).mod(Q)
        if (x.multiply(x).mod(Q) != xx) return null
        if (x.signum() == 0 && sign) return null // RFC 8032: x = 0 with sign bit set is invalid
        if (x.testBit(0) != sign) x = Q.subtract(x)
        return x
    }

    /**
     * Decodes a 32-byte point encoding (little-endian y, top bit = sign
     * of x). Rejects non-canonical y (≥ q) and unrecoverable points.
     */
    private fun decodePoint(bytes: ByteArray): Point? {
        if (bytes.size != 32) return null
        val sign = bytes[31].toInt() and 0x80 != 0
        val yBytes = bytes.copyOf()
        yBytes[31] = (yBytes[31].toInt() and 0x7F).toByte()
        val y = littleEndian(yBytes)
        if (y >= Q) return null
        val x = recoverX(y, sign) ?: return null
        return Point(x, y, BigInteger.ONE, x.multiply(y).mod(Q))
    }

    private fun littleEndian(bytes: ByteArray): BigInteger =
        BigInteger(1, bytes.reversedArray())

    /** Projective point equality: x1/z1 = x2/z2 and y1/z1 = y2/z2 (mod q). */
    private fun samePoint(p: Point, q: Point): Boolean =
        p.x.multiply(q.z).mod(Q) == q.x.multiply(p.z).mod(Q) &&
            p.y.multiply(q.z).mod(Q) == q.y.multiply(p.z).mod(Q)

    /**
     * RFC 8032 verification: true iff [signature] (R ‖ S, 64 bytes) is a
     * valid Ed25519 signature of [message] under [publicKey] (32 bytes).
     * Any malformed input is simply false.
     */
    fun verify(publicKey: ByteArray, message: ByteArray, signature: ByteArray): Boolean {
        if (publicKey.size != 32 || signature.size != 64) return false
        val a = decodePoint(publicKey) ?: return false
        val rEncoded = signature.copyOfRange(0, 32)
        val r = decodePoint(rEncoded) ?: return false
        val s = littleEndian(signature.copyOfRange(32, 64))
        if (s >= L) return false
        val h = littleEndian(
            MessageDigest.getInstance("SHA-512")
                .digest(rEncoded + publicKey + message)
        ).mod(L)
        return samePoint(scalarMultiply(BASE, s), add(r, scalarMultiply(a, h)))
    }
}
