package com.winlator.core;

import static org.junit.Assert.assertEquals;

import org.junit.Test;

/** GalAether: per-game Windows locale mapping used by PC mode. */
public class GalAetherPcLocaleTest {

    @Test
    public void defaultIsJapanese() {
        assertEquals("ja_JP", GalAetherPcLocale.DEFAULT_LOCALE);
        assertEquals("galaether_locale", GalAetherPcLocale.EXTRA_LOCALE);
    }

    @Test
    public void normalizeAcceptsAllFiveAndVariants() {
        assertEquals("ja_JP", GalAetherPcLocale.normalize("ja_JP"));
        assertEquals("zh_CN", GalAetherPcLocale.normalize("zh-CN"));
        assertEquals("zh_TW", GalAetherPcLocale.normalize(" zh_tw.UTF-8 "));
        assertEquals("en_US", GalAetherPcLocale.normalize("EN_us"));
        assertEquals("ko_KR", GalAetherPcLocale.normalize("ko-KR.utf8"));
    }

    @Test
    public void unknownFallsBackToJapanese() {
        assertEquals("ja_JP", GalAetherPcLocale.normalize(null));
        assertEquals("ja_JP", GalAetherPcLocale.normalize(""));
        assertEquals("ja_JP", GalAetherPcLocale.normalize("fr_FR"));
        assertEquals(932, GalAetherPcLocale.codePage("xx"));
        assertEquals("0411", GalAetherPcLocale.localeId(null));
    }

    @Test
    public void codePages() {
        assertEquals(932, GalAetherPcLocale.codePage("ja_JP"));
        assertEquals(936, GalAetherPcLocale.codePage("zh_CN"));
        assertEquals(950, GalAetherPcLocale.codePage("zh_TW"));
        assertEquals(949, GalAetherPcLocale.codePage("ko_KR"));
        assertEquals(1252, GalAetherPcLocale.codePage("en_US"));
    }

    @Test
    public void oemCodePages() {
        assertEquals(932, GalAetherPcLocale.oemCodePage("ja_JP"));
        assertEquals(936, GalAetherPcLocale.oemCodePage("zh_CN"));
        assertEquals(950, GalAetherPcLocale.oemCodePage("zh_TW"));
        assertEquals(949, GalAetherPcLocale.oemCodePage("ko_KR"));
        assertEquals(437, GalAetherPcLocale.oemCodePage("en_US"));
    }

    @Test
    public void macCodePages() {
        assertEquals(10001, GalAetherPcLocale.macCodePage("ja_JP"));
        assertEquals(10008, GalAetherPcLocale.macCodePage("zh_CN"));
        assertEquals(10002, GalAetherPcLocale.macCodePage("zh_TW"));
        assertEquals(10003, GalAetherPcLocale.macCodePage("ko_KR"));
        assertEquals(10000, GalAetherPcLocale.macCodePage("en_US"));
    }

    @Test
    public void localeIds() {
        assertEquals("0411", GalAetherPcLocale.localeId("ja_JP"));
        assertEquals("0804", GalAetherPcLocale.localeId("zh_CN"));
        assertEquals("0404", GalAetherPcLocale.localeId("zh_TW"));
        assertEquals("0412", GalAetherPcLocale.localeId("ko_KR"));
        assertEquals("0409", GalAetherPcLocale.localeId("en_US"));
    }

    @Test
    public void localeNames() {
        assertEquals("ja-JP", GalAetherPcLocale.localeName(null));
        assertEquals("ko-KR", GalAetherPcLocale.localeName("ko_KR"));
        assertEquals("en_US.UTF-8", GalAetherPcLocale.unixLocale("en-us"));
        assertEquals("zh_TW.UTF-8", GalAetherPcLocale.unixLocale("zh_TW"));
    }
}
