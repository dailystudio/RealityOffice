package com.therealityteam.aeropages.ui

internal class MorphPicture(private val data: ByteArray) {
    private val hash = data.contentHashCode()

    override fun hashCode() = hash
    override fun equals(other: Any?) = other is MorphPicture && hash == other.hash && data.contentEquals(other.data)
}
