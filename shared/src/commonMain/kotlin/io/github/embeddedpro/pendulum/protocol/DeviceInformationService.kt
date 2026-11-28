package io.github.embeddedpro.pendulum.protocol

/** GATT identifiers of the standard Device Information service. */
object DeviceInformationService {
    private const val BASE_SUFFIX = "-0000-1000-8000-00805f9b34fb"

    val service: String = uuid(0x180A)
    val modelNumber: String = uuid(0x2A24)
    val firmwareRevision: String = uuid(0x2A26)
    val softwareRevision: String = uuid(0x2A28)
    val manufacturerName: String = uuid(0x2A29)

    private fun uuid(shortId: Int): String = "0000" + shortId.toString(16).padStart(4, '0') + BASE_SUFFIX
}
