package io.github.pranavm716.vgmixr.testing

import java.time.Clock
import java.time.Instant
import java.time.ZoneId
import java.time.ZoneOffset

/** A clock showing [nowMs], such as a test scheduler's virtual time. */
class MutableClock(private val nowMs: () -> Long) : Clock() {
    override fun getZone(): ZoneId = ZoneOffset.UTC

    override fun withZone(zone: ZoneId): Clock = this

    override fun instant(): Instant = Instant.ofEpochMilli(nowMs())
}
