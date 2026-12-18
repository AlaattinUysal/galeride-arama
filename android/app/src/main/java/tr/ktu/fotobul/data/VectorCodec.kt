package tr.ktu.fotobul.data

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Vektörler veritabanında little-endian float32 BLOB olarak saklanır (Python tarafıyla aynı biçim). */
object VectorCodec {
    fun encode(v: FloatArray): ByteArray {
        val buf = ByteBuffer.allocate(v.size * 4).order(ByteOrder.LITTLE_ENDIAN)
        buf.asFloatBuffer().put(v)
        return buf.array()
    }

    fun decode(bytes: ByteArray): FloatArray {
        val out = FloatArray(bytes.size / 4)
        ByteBuffer.wrap(bytes).order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(out)
        return out
    }
}
