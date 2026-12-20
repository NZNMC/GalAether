package com.winlator.winhandler;

import org.junit.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;

import static org.junit.Assert.*;

public class GameLaunchTest {
    private static final class RecordingHandler extends WinHandler {
        int calls;
        String executable, parameters;

        RecordingHandler() { super(null); }

        @Override
        protected void addAction(Runnable command) { command.run(); }

        @Override
        protected boolean sendPacket(int port) {
            calls++;
            sendData.flip();
            assertEquals(RequestCodes.EXEC, sendData.get());
            executable = readArgument();
            parameters = readArgument();
            assertFalse(sendData.hasRemaining());
            return true;
        }

        private String readArgument() {
            byte[] bytes = new byte[sendData.getInt()];
            sendData.get(bytes);
            return new String(bytes, StandardCharsets.UTF_8);
        }
    }

    @Test
    public void fileManagerRecoveryKeepsFullSelectedPathAsOneArgument() {
        RecordingHandler handler = new RecordingHandler();
        String path = "/storage/emulated/0/Download/春の物語/汉化 补丁/游戏 (简中).exe";
        assertTrue(handler.startGameFile(path));
        assertEquals(1, handler.calls);
        assertEquals("C:\\windows\\system32\\start.exe", handler.executable);
        assertEquals("/unix \"" + path + "\"", handler.parameters);
    }

    @Test
    public void oversizedUnicodePathDoesNotCrashOrStartATruncatedFile() {
        RecordingHandler handler = new RecordingHandler();
        char[] longName = new char[100];
        Arrays.fill(longName, '遊');
        assertFalse(handler.startGameFile("/storage/games/" + new String(longName) + ".exe"));
        assertEquals(0, handler.calls);
    }
}
