package com.liuyao.demo.physics

import com.liuyao.demo.util.Hash
import java.io.ByteArrayOutputStream

/**
 * 参数哈希（规范 §8 的 `paramsHash`）：`SHA256(canonicalBytes(P))`。
 *
 * 规范化规则：
 * - 小端；
 * - float 写原始 4 字节（`toRawBits`），不走十进制文本；
 * - int 写 4 字节；bool 写 1 字节；
 * - 字段顺序 = [canonicalBytes] 里的书写顺序，**写死在代码里**；
 * - [Params.deviations] 整段按 UTF-8 计入，长度前缀防拼接歧义。
 *
 * **不再手工数字段个数**：以前用 `FLOAT_FIELDS = 27` 预分配缓冲区，
 * 加字段忘了改它就会 `BufferOverflowException`（真出过一次）。现在写入器自己增长，
 * 结构上不可能算错。
 */
internal object ParamHash {

    /** 规范化格式版本。任何字段增删、顺序调整、编码变化都必须 +1。 */
    private const val FORMAT = 1

    fun of(p: Params): String = Hash.sha256Hex(canonicalBytes(p))

    fun canonicalBytes(p: Params): ByteArray {
        val w = Writer()

        w.int(FORMAT)

        // 几何
        w.float(p.geometry.r)
        w.float(p.geometry.h)
        w.float(p.geometry.holeSide)
        w.float(p.geometry.m)
        w.float(p.geometry.lx)
        w.float(p.geometry.ly)
        w.float(p.geometry.lz)
        w.int(p.geometry.container.ordinal)
        w.float(p.geometry.boxOrigin.x)
        w.float(p.geometry.boxOrigin.y)
        w.float(p.geometry.boxOrigin.z)

        // 材料
        w.float(p.material.muCW)
        w.float(p.material.eCW)
        w.float(p.material.muCC)
        w.float(p.material.eCC)

        // 求解器
        w.float(p.solver.dt)
        w.int(p.solver.iterations)
        w.float(p.solver.cfmEps)
        w.float(p.solver.baumgarte)
        w.float(p.solver.slop)
        w.float(p.solver.margin)
        w.float(p.solver.vRef)

        // 停稳
        w.float(p.settle.epsV)
        w.float(p.settle.epsW)
        w.int(p.settle.settleSteps)
        w.float(p.settle.wakeSpeed)
        w.float(p.settle.sleepMovePos)
        w.float(p.settle.sleepMoveAngle)
        w.float(p.settle.maxPushSpeed)
        w.float(p.settle.staticFrictionRatio)
        w.float(p.settle.spinFrictionGain)
        w.float(p.settle.rollDecel)

        // 限幅
        w.int(p.limits.maxSteps)
        w.float(p.limits.fMax)
        w.float(p.limits.omegaMax)

        // 模式与约定
        w.int(p.conventions.simpleSideSign)
        w.bool(p.conventions.edgeVoidsSession)

        // §14 的差异 + 本项目新增项
        w.lengthPrefixed(p.deviations.toByteArray(Charsets.UTF_8))

        return w.toByteArray()
    }

    /** 小端写入器，自己增长，不预分配。 */
    private class Writer {
        private val out = ByteArrayOutputStream(256)

        fun int(v: Int) {
            out.write(v and 0xFF)
            out.write((v ushr 8) and 0xFF)
            out.write((v ushr 16) and 0xFF)
            out.write((v ushr 24) and 0xFF)
        }

        fun float(v: Float) = int(v.toRawBits())

        fun bool(v: Boolean) = out.write(if (v) 1 else 0)

        fun lengthPrefixed(bytes: ByteArray) {
            int(bytes.size)
            out.write(bytes, 0, bytes.size)
        }

        fun toByteArray(): ByteArray = out.toByteArray()
    }
}
