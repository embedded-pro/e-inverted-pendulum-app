package io.github.embeddedpro.pendulum.link

import io.github.embeddedpro.pendulum.protocol.DeviceInformation
import io.github.embeddedpro.pendulum.protocol.DeviceInformationService

private val identityCharacteristics =
    listOf(
        DeviceInformationService.softwareRevision,
        DeviceInformationService.firmwareRevision,
        DeviceInformationService.manufacturerName,
        DeviceInformationService.modelNumber,
    ).map { CharacteristicId(DeviceInformationService.service, it) }

/**
 * Reads the Device Information service. Null when the robot has none of its values;
 * a failure other than NOT_FOUND is returned as it is.
 */
internal suspend fun Connection.readDeviceInformation(): TransportResult<DeviceInformation?> {
    val texts =
        identityCharacteristics.map { id ->
            when (val read = read(id)) {
                is TransportResult.Success -> read.value.decodeToString()
                is TransportResult.Failure -> if (read.error == TransportError.NOT_FOUND) null else return read
            }
        }
    if (texts.all { it == null }) return TransportResult.Success(null)
    val (software, firmware, manufacturer, model) = texts
    return TransportResult.Success(DeviceInformation(software, firmware, manufacturer, model))
}
