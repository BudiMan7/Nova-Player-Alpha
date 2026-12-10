package app.nova.player.settings

import app.nova.player.domain.SortKey
import app.nova.player.domain.SortSpec
import app.nova.player.playback.AspectMode
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Every field different from its default, so a round trip proves that nothing is dropped. */
private val EVERYTHING_CHANGED = AppSettings(
    resumePlayback = false, autoPlayNext = false, seekStepSec = 30, seekMode = SeekMode.PRECISE,
    bufferMb = 256, backgroundPlayback = true, pictureInPicture = false, orientation = OrientationMode.LANDSCAPE,
    videoOutput = VideoOutput.GPU_NEXT, decoder = DecoderMode.SOFTWARE, quality = QualityPreset.HIGH,
    deband = true, toneMapping = ToneMapping.HABLE, fastDecode = true, defaultAspect = AspectMode.RATIO_21_9,
    audioChannels = AudioChannels.STEREO, normalization = Normalization.EBU_R128, pitchCorrection = false,
    audioLanguages = "jpn,ja",
    subtitleScale = 1.5f, subtitleColor = SubtitleColor.YELLOW, subtitleOutline = SubtitleOutline.HEAVY,
    subtitleShadow = SubtitleShadow.STRONG, subtitleBold = true, subtitlePosition = 80,
    subtitleFont = SubtitleFont.SERIF, subtitleForceStyle = true, subtitleLanguages = "ind",
    gestureSeek = false, gestureBrightness = false, gestureVolume = false, doubleTapSeek = false,
    showThumbnails = false, libraryLayout = LibraryLayout.LIST, sort = SortSpec(SortKey.SIZE, true),
)

class SettingsCodecTest {
    @Test fun defaultsRoundTrip() {
        assertEquals(AppSettings(), SettingsCodec.decode(SettingsCodec.encode(AppSettings())))
    }

    @Test fun everyFieldSurvivesARoundTrip() {
        assertEquals(EVERYTHING_CHANGED, SettingsCodec.decode(SettingsCodec.encode(EVERYTHING_CHANGED)))
    }

    @Test fun anEmptyStoreGivesTheDefaults() {
        assertEquals(AppSettings(), SettingsCodec.decode(emptyMap()))
    }

    @Test fun encodedKeysAreUniqueAndOnePerField() {
        val keys = SettingsCodec.encode(AppSettings()).keys
        assertEquals(keys.size, keys.toSet().size)
        // one stored key per instance field: a new setting that the codec forgets fails here
        val fields = AppSettings::class.java.declaredFields.count { !java.lang.reflect.Modifier.isStatic(it.modifiers) }
        assertEquals(fields, keys.size)
    }

    @Test fun damagedEntriesFallBackPerSetting() {
        val damaged = SettingsCodec.encode(EVERYTHING_CHANGED).toMutableMap()
        damaged[SettingsCodec.Key.DECODER] = "WARP_DRIVE"
        damaged[SettingsCodec.Key.RESUME] = "maybe"
        damaged[SettingsCodec.Key.SEEK_STEP] = "7"
        damaged[SettingsCodec.Key.BUFFER] = "lots"
        damaged[SettingsCodec.Key.SUB_SCALE] = "NaN"
        damaged[SettingsCodec.Key.SORT] = "###"
        val s = SettingsCodec.decode(damaged)
        val d = AppSettings()
        assertEquals(d.decoder, s.decoder)
        assertEquals(d.resumePlayback, s.resumePlayback)
        assertEquals(d.seekStepSec, s.seekStepSec)
        assertEquals(d.bufferMb, s.bufferMb)
        assertEquals(d.subtitleScale, s.subtitleScale, 0f)
        assertEquals(SortSpec.Default, s.sort)
        // the untouched entries keep their stored value
        assertEquals(EVERYTHING_CHANGED.videoOutput, s.videoOutput)
        assertEquals(EVERYTHING_CHANGED.subtitleFont, s.subtitleFont)
    }

    @Test fun numbersAreClampedIntoTheirRange() {
        val m = SettingsCodec.encode(AppSettings()).toMutableMap()
        m[SettingsCodec.Key.SUB_SCALE] = "99"
        m[SettingsCodec.Key.SUB_POS] = "-40"
        val s = SettingsCodec.decode(m)
        assertEquals(AppSettings.SUBTITLE_SCALE_MAX, s.subtitleScale, 0f)
        assertEquals(AppSettings.SUBTITLE_POSITION_MIN, s.subtitlePosition)
    }

    @Test fun languageListsAreSanitized() {
        val m = SettingsCodec.encode(AppSettings()).toMutableMap()
        m[SettingsCodec.Key.AUDIO_LANGS] = " ENG , eng, xx1, , jpn,toolong,e"
        m[SettingsCodec.Key.SUB_LANGS] = "../etc"
        val s = SettingsCodec.decode(m)
        assertEquals("eng,jpn", s.audioLanguages)
        assertEquals("", s.subtitleLanguages)
    }

    @Test fun floatsAreWrittenWithADotInEveryLocale() {
        val old = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale("id", "ID"))
        try {
            assertEquals("1.50", SettingsCodec.encode(AppSettings(subtitleScale = 1.5f))[SettingsCodec.Key.SUB_SCALE])
        } finally {
            java.util.Locale.setDefault(old)
        }
    }
}

class MpvSettingsMapperTest {
    private val paths = MpvPaths("/data/user/0/app/files", "/data/user/0/app/cache")

    @Test fun defaultEngineConfig() {
        val c = MpvSettingsMapper.engineConfig(AppSettings(), paths)
        assertEquals("gpu", c.vo)
        assertEquals("mediacodec,mediacodec-copy", c.hwdec)
        assertNull(c.profile)
        assertEquals(64L * 1024 * 1024, c.demuxerMaxBytes)
        assertEquals(32L * 1024 * 1024, c.demuxerMaxBackBytes)
        assertEquals(paths.configDir, c.configDir)
        assertEquals(paths.cacheDir, c.cacheDir)
    }

    @Test fun engineConfigFollowsTheSettings() {
        val c = MpvSettingsMapper.engineConfig(EVERYTHING_CHANGED, paths)
        assertEquals("gpu-next", c.vo)
        assertEquals("no", c.hwdec)
        assertEquals("high-quality", c.profile)
        assertEquals(256L * 1024 * 1024, c.demuxerMaxBytes)
        assertEquals("fast", MpvSettingsMapper.engineConfig(AppSettings(quality = QualityPreset.FAST)).profile)
    }

    @Test fun preInitOptionsPutTheProfileFirstAndIncludePaths() {
        val opts = MpvSettingsMapper.engineConfig(AppSettings(quality = QualityPreset.FAST), paths).preInitOptions()
        assertEquals("profile" to "fast", opts.first())
        assertTrue(opts.contains("config" to "yes"))
        assertTrue(opts.contains("config-dir" to paths.configDir))
        assertTrue(opts.contains("gpu-shader-cache-dir" to paths.cacheDir))
        assertTrue(opts.contains("demuxer-max-bytes" to (64L * 1024 * 1024).toString()))
        val without = MpvSettingsMapper.engineConfig(AppSettings()).preInitOptions().map { it.first }
        assertFalse("profile" in without)
        assertFalse("config-dir" in without)
    }

    @Test fun liveDefaults() {
        val p = MpvSettingsMapper.liveProperties(AppSettings())
        assertEquals("no", p["deband"])
        assertEquals("auto", p["tone-mapping"])
        assertEquals("no", p["vd-lavc-fast"])
        assertEquals("default", p["vd-lavc-skiploopfilter"])
        assertEquals("auto-safe", p["audio-channels"])
        assertEquals("", p["af"])
        assertEquals("yes", p["audio-pitch-correction"])
        assertEquals("200", p["volume-max"])
        assertEquals("default", p["hr-seek"])
        assertEquals("1.00", p["sub-scale"])
        assertEquals("1.0/1.0/1.0", p["sub-color"])
        assertEquals("1.65", p["sub-outline-size"])
        assertEquals("0.0", p["sub-shadow-offset"])
        assertEquals("no", p["sub-bold"])
        assertEquals("100", p["sub-pos"])
        assertEquals("sans-serif", p["sub-font"])
        assertEquals("scale", p["sub-ass-override"])
    }

    @Test fun liveValuesFollowTheSettings() {
        val p = MpvSettingsMapper.liveProperties(EVERYTHING_CHANGED)
        assertEquals("yes", p["deband"])
        assertEquals("hable", p["tone-mapping"])
        assertEquals("yes", p["vd-lavc-fast"])
        assertEquals("nonref", p["vd-lavc-skiploopfilter"])
        assertEquals("stereo", p["audio-channels"])
        assertEquals("lavfi=loudnorm", p["af"])
        assertEquals("no", p["audio-pitch-correction"])
        assertEquals("jpn,ja", p["alang"])
        assertEquals("ind", p["slang"])
        assertEquals("yes", p["hr-seek"])
        assertEquals("1.50", p["sub-scale"])
        assertEquals("1.0/1.0/0.0", p["sub-color"])
        assertEquals("3.50", p["sub-outline-size"])
        assertEquals("2.0", p["sub-shadow-offset"])
        assertEquals("yes", p["sub-bold"])
        assertEquals("80", p["sub-pos"])
        assertEquals("serif", p["sub-font"])
        assertEquals("force", p["sub-ass-override"])
        assertEquals("lavfi=dynaudnorm", MpvSettingsMapper.liveProperties(AppSettings(normalization = Normalization.DYNAMIC))["af"])
    }

    @Test fun liveNumbersUseADotInEveryLocale() {
        val old = java.util.Locale.getDefault()
        java.util.Locale.setDefault(java.util.Locale("id", "ID"))
        try {
            val p = MpvSettingsMapper.liveProperties(AppSettings(subtitleScale = 1.2f))
            assertEquals("1.20", p["sub-scale"])
            assertEquals("1.65", p["sub-outline-size"])
        } finally {
            java.util.Locale.setDefault(old)
        }
    }

    @Test fun changedReturnsOnlyWhatDiffers() {
        val a = MpvSettingsMapper.liveProperties(AppSettings())
        assertEquals(a.size, MpvSettingsMapper.changed(null, a).size)
        assertTrue(MpvSettingsMapper.changed(a, a).isEmpty())
        val b = MpvSettingsMapper.liveProperties(AppSettings(deband = true, subtitleBold = true))
        assertEquals(listOf("deband" to "yes", "sub-bold" to "yes"), MpvSettingsMapper.changed(a, b))
    }

    @Test fun orderIsStable() {
        assertEquals(
            MpvSettingsMapper.liveProperties(AppSettings()).keys.toList(),
            MpvSettingsMapper.liveProperties(EVERYTHING_CHANGED).keys.toList(),
        )
    }

    /**
     * Writes every option=value pair the mapper can produce to the file named by -Dnova.export, for
     * tools/verify_mpv_values.py. Without the property the test only checks that the list is sane.
     */
    @Test fun exportEveryPossibleOptionValue() {
        val pairs = sortedSetOf<String>()
        fun collect(s: AppSettings) {
            MpvSettingsMapper.liveProperties(s).forEach { (k, v) -> pairs += "$k=$v" }
            MpvSettingsMapper.engineConfig(s, paths).preInitOptions().forEach { (k, v) -> pairs += "$k=$v" }
        }
        collect(AppSettings())
        collect(EVERYTHING_CHANGED)
        for (spec in SettingsSchema.all) {
            val base = AppSettings()
            when (spec) {
                is ChoiceSpec -> spec.options.forEach { collect(spec.select(base, it.id)) }
                is ToggleSpec -> { collect(spec.set(base, true)); collect(spec.set(base, false)) }
                is SliderSpec -> { collect(spec.set(base, spec.min)); collect(spec.set(base, spec.max)) }
            }
        }
        assertTrue(pairs.size > 40)
        System.getProperty("nova.export")?.let { File(it).writeText(pairs.joinToString("\n") + "\n") }
    }
}

class SettingsSchemaTest {
    private val base = AppSettings()
    private val paths = MpvPaths("/files", "/cache")

    @Test fun idsAreUnique() {
        val ids = SettingsSchema.all.map { it.id }
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun everySectionHasSettings() {
        for (section in SettingsSection.values()) assertTrue(section.name, SettingsSchema.inSection(section).isNotEmpty())
    }

    @Test fun togglesFlipAndRoundTrip() {
        for (spec in SettingsSchema.all.filterIsInstance<ToggleSpec>()) {
            val flipped = spec.set(base, !spec.get(base))
            assertNotEquals(spec.id, spec.get(base), spec.get(flipped))
            assertEquals(spec.id, flipped, SettingsCodec.decode(SettingsCodec.encode(flipped)))
            assertEquals(spec.id, base, spec.set(flipped, spec.get(base)))
        }
    }

    @Test fun everyChoiceOptionIsSelectableAndStored() {
        for (spec in SettingsSchema.all.filterIsInstance<ChoiceSpec>()) {
            assertTrue(spec.id + " default must be an option", spec.options.any { it.id == spec.current(base) })
            assertEquals(spec.id, spec.options.size, spec.options.map { it.id }.toSet().size)
            for (option in spec.options) {
                val changed = spec.select(base, option.id)
                assertEquals("${spec.id}/${option.id}", option.id, spec.current(changed))
                assertEquals("${spec.id}/${option.id}", changed, SettingsCodec.decode(SettingsCodec.encode(changed)))
            }
        }
    }

    @Test fun anUnknownChoiceIdLeavesTheSettingAlone() {
        for (spec in SettingsSchema.all.filterIsInstance<ChoiceSpec>()) {
            val before = spec.current(base)
            val after = spec.current(spec.select(base, "no-such-option"))
            // free-form language lists accept any id (the codec sanitizes it); enum settings must not change
            if (spec.id.endsWith("_language")) continue
            assertEquals(spec.id, before, after)
        }
    }

    @Test fun slidersStayInRangeAndRoundTrip() {
        for (spec in SettingsSchema.all.filterIsInstance<SliderSpec>()) {
            assertTrue(spec.id, spec.min < spec.max && spec.step > 0)
            assertTrue(spec.id, spec.get(base) in spec.min..spec.max)
            for (v in listOf(spec.min, spec.max, (spec.min + spec.max) / 2)) {
                val changed = spec.set(base, v)
                assertEquals(spec.id, changed, SettingsCodec.decode(SettingsCodec.encode(changed)))
            }
            assertEquals(spec.id, spec.min, spec.get(spec.set(base, spec.min - 10)), 0.0001f)
            assertEquals(spec.id, spec.max, spec.get(spec.set(base, spec.max + 10)), 0.0001f)
            assertTrue(spec.id, spec.steps >= 0)
            assertTrue(spec.id, spec.format(spec.get(base)).isNotBlank())
        }
    }

    /**
     * The hint on a setting must tell the truth: a setting that claims to apply immediately must
     * change a live mpv property and no start-up option; "next video" settings must change one of
     * the two; app-only settings must not touch mpv at all.
     */
    @Test fun appliesMatchesWhatTheMapperDoes() {
        fun variants(spec: SettingSpec): List<AppSettings> = when (spec) {
            is ToggleSpec -> listOf(spec.set(base, !spec.get(base)))
            is ChoiceSpec -> spec.options.filter { it.id != spec.current(base) }.map { spec.select(base, it.id) }
            is SliderSpec -> listOf(spec.set(base, spec.min), spec.set(base, spec.max)).filter { it != base }
        }
        for (spec in SettingsSchema.all) {
            val list = variants(spec)
            assertTrue("${spec.id} has a variant", list.isNotEmpty())
            for (changed in list) {
                val config = MpvSettingsMapper.engineConfig(base, paths) != MpvSettingsMapper.engineConfig(changed, paths)
                val live = MpvSettingsMapper.liveProperties(base) != MpvSettingsMapper.liveProperties(changed)
                when (spec.applies) {
                    Applies.NOW -> assertTrue("${spec.id} claims NOW", live && !config)
                    Applies.NEXT_VIDEO -> assertTrue("${spec.id} claims NEXT_VIDEO", live || config)
                    Applies.APP -> assertTrue("${spec.id} claims APP", !live && !config)
                }
            }
        }
    }

    @Test fun onlyNextVideoSettingsShowAHint() {
        for (spec in SettingsSchema.all) assertEquals(spec.id, spec.applies == Applies.NEXT_VIDEO, spec.applies.hint != null)
    }

    @Test fun experimentalSettingsAreFlagged() {
        val flagged = SettingsSchema.all.filter { it.experimental }.map { it.id }.toSet()
        assertEquals(setOf("renderer", "quality"), flagged)
    }
}
