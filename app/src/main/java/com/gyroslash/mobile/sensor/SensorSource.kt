package com.gyroslash.mobile.sensor

data class Sample(
    val t: Long,
    val q: FloatArray,
    val g: FloatArray,
    /** Yerçekimsiz ivme, m/s². Telefonda bu sensör yoksa null. */
    val a: FloatArray? = null
)

interface SensorSource {
    fun start(onSample: (Sample) -> Unit)
    fun stop()
}
