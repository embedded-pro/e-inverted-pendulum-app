package io.github.embeddedpro.pendulum.protocol

internal fun bytes(vararg values: Int): ByteArray = ByteArray(values.size) { values[it].toByte() }
