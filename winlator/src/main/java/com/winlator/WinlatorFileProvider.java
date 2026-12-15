package com.winlator;

import androidx.core.content.FileProvider;

/**
 * GalAether addition (not in upstream Winlator).
 * The host app already declares androidx.core.content.FileProvider, and the
 * manifest merger keys providers by class name, so Winlator needs its own
 * subclass to declare a second provider with a different authority.
 */
public class WinlatorFileProvider extends FileProvider {
}
