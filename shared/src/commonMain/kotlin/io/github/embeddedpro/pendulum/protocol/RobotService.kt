package io.github.embeddedpro.pendulum.protocol

/** GATT identifiers of the robot control service. */
object RobotService {
    private const val BASE_SUFFIX = "-5f6e-4d2b-9a3c-8e1f4b6d2a70"

    val service: String = uuid(0x0001)
    val motion: String = uuid(0x0002)
    val mode: String = uuid(0x0003)
    val telemetry: String = uuid(0x0004)
    val tuning: String = uuid(0x0005)
    val calibration: String = uuid(0x0006)

    val characteristics: List<String> = listOf(motion, mode, telemetry, tuning, calibration)

    private fun uuid(shortId: Int): String = "c7a1" + shortId.toString(16).padStart(4, '0') + BASE_SUFFIX
}
