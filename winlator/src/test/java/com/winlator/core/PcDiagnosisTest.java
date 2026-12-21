package com.winlator.core;

import java.util.Arrays;
import org.junit.Test;
import static org.junit.Assert.*;

public class PcDiagnosisTest {
    @Test public void windowsToolsAreNotGameFrames() {
        for (String app : new String[]{"WFM.EXE","Explorer.exe","wineboot.exe","winhandler.exe","",null})
            assertFalse(PcDiagnosis.isGameWindow(app));
        assertTrue(PcDiagnosis.isGameWindow("Summer.exe"));
        assertFalse(PcDiagnosis.isGameWindow("C:\\windows\\explorer.exe\0Wine"));
        assertFalse(PcDiagnosis.isGameWindow("SteamWebHelper.exe"));
        assertEquals("Summer.exe", PcDiagnosis.programName("D:\\Game\\Summer.exe\0Wine"));
        assertEquals(PcDiagnosis.EARLY_EXIT,PcDiagnosis.stage(false,false,false,true));
        assertEquals(PcDiagnosis.FILE_MANAGER,PcDiagnosis.stage(false,false,true,true));
        assertEquals(PcDiagnosis.WINDOW,PcDiagnosis.stage(true,false,true,false));
        assertEquals(PcDiagnosis.DRAWING,PcDiagnosis.stage(true,true,false,false));
    }

    @Test public void blackSampleToleratesCursorButNotColorOrMissingData() {
        int[] frame = new int[32*18];
        assertFalse(PcDiagnosis.nearBlack(new int[0]));
        Arrays.fill(frame,0xff080808);
        Arrays.fill(frame,0,4,0xffffffff);
        assertTrue(PcDiagnosis.nearBlack(frame));
        Arrays.fill(frame,0,60,0xff000080);
        assertFalse(PcDiagnosis.nearBlack(frame));
    }
}
