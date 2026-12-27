package dev.fnc314.gradle.plugins.buildviewer.ui

import com.github.ajalt.mordant.input.KeyboardEvent
import com.github.ajalt.mordant.input.RawModeScope
import com.github.ajalt.mordant.input.enterRawModeOrNull
import com.github.ajalt.mordant.input.isCtrlC
import com.github.ajalt.mordant.terminal.Terminal
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.nio.charset.StandardCharsets
import kotlin.time.Duration

/**
 * Functional callback supplying a freshly loaded [dev.fnc314.gradle.plugins.buildviewer.model.BuildReportIndex].
 */
public fun interface BuildReportReloader {
  /**
   * Reloads the workspace build report index from its configured source.
   *
   * @return Freshly loaded [dev.fnc314.gradle.plugins.buildviewer.model.BuildReportIndex].
   */
  public operator fun invoke(): dev.fnc314.gradle.plugins.buildviewer.model.BuildReportIndex
}

/**
 * Normalized user input actions consumed by [BuildViewerApp].
 */
internal sealed interface ViewerKey {
  /** Move selection up one row. */
  data object MoveUp : ViewerKey

  /** Move selection down one row. */
  data object MoveDown : ViewerKey

  /** Expand a collapsed folder, enter its first child, or confirm filter input. */
  data object ExpandOrEnter : ViewerKey

  /** Collapse an expanded folder or jump to its parent row. */
  data object Collapse : ViewerKey

  /** Jump to the first row in the explorer tree. */
  data object JumpTop : ViewerKey

  /** Jump to the last row in the explorer tree. */
  data object JumpBottom : ViewerKey

  /** Advance to the next inspector tab. */
  data object NextTab : ViewerKey

  /** Return to the previous inspector tab. */
  data object PrevTab : ViewerKey

  /**
   * Activate a specific [InspectorTab].
   *
   * @property tab Target inspector tab to display.
   */
  data class SelectTab(internal val tab: InspectorTab) : ViewerKey

  /** Scroll the right-hand inspector pane down. */
  data object ScrollInspectorDown : ViewerKey

  /** Scroll the right-hand inspector pane up. */
  data object ScrollInspectorUp : ViewerKey

  /** Begin inline `/` filter editing. */
  data object StartFilter : ViewerKey

  /** Trigger report reload (`r`). */
  data object Reload : ViewerKey

  /** Quit the interactive viewer. */
  data object Quit : ViewerKey

  /** Delete the last character in inline filter editing mode. */
  data object Backspace : ViewerKey

  /** Bare `Esc` press (cancel filter or quit in normal mode). */
  data object Escape : ViewerKey

  /**
   * Printable character entered during inline filter editing.
   *
   * @property ch Decoded printable character.
   */
  data class TextChar(internal val ch: Char) : ViewerKey

  /** Unmapped or special key sequence that should be safely ignored. */
  data object Ignored : ViewerKey

  /** End of input stream. */
  data object Eof : ViewerKey
}

/**
 * Abstraction over interactive terminal I/O supporting Mordant raw mode, POSIX `/dev/tty`
 * fallback inside Gradle, and scripted in-memory sessions for headless unit testing.
 */
internal interface TerminalIoSession : AutoCloseable {
  /** Current terminal width in columns. */
  val width: Int

  /** Current terminal height in rows. */
  val height: Int

  /** Reads the next normalized [ViewerKey], interpreting printable chars when [filterMode] is `true`. */
  fun readKey(filterMode: Boolean): ViewerKey

  /** Writes a complete ANSI frame to the terminal output. */
  fun writeFrame(ansiFrame: String)

  override fun close()
}

/**
 * Attempts to open an interactive [TerminalIoSession], preferring Mordant's JNA raw mode
 * when attached to a real console and falling back to POSIX `/dev/tty` (or explicit [ttyPath]).
 * Returns `null` in headless environments (such as detached Gradle daemons or CI).
 */
internal fun openInteractiveTerminalSession(terminal: Terminal, ttyPath: String? = null): TerminalIoSession? {
  if (ttyPath != null) {
    return runCatching { PosixDevTtySession(File(ttyPath)) }.getOrNull()
  }
  if (System.console() != null) {
    val rawScope = runCatching { terminal.enterRawModeOrNull() }.getOrNull()
    if (rawScope != null) {
      return MordantRawTerminalSession(terminal, rawScope)
    }
  }
  return runCatching { PosixDevTtySession(File("/dev/tty")) }.getOrNull()
}

/**
 * Maps a Mordant [KeyboardEvent] into a normalized [ViewerKey].
 */
internal fun mapKeyboardEvent(event: KeyboardEvent, filterMode: Boolean): ViewerKey {
  if (event.isCtrlC) return ViewerKey.Quit
  if (filterMode) {
    return mapFilterKeyboardEvent(event)
  }
  return when {
    event.ctrl && event.key.equals("u", ignoreCase = true) -> ViewerKey.ScrollInspectorUp
    event.ctrl && event.key.equals("d", ignoreCase = true) -> ViewerKey.ScrollInspectorDown
    event.alt -> ViewerKey.Ignored
    else -> mapNormalKeyName(event.key, event.shift)
  }
}

private fun mapFilterKeyboardEvent(event: KeyboardEvent): ViewerKey = when {
  event.key == "Escape" -> ViewerKey.Escape
  event.key == "Enter" || event.key == "\r" || event.key == "\n" -> ViewerKey.ExpandOrEnter
  event.key == "Backspace" || event.key == "\b" || event.key == "\u007f" -> ViewerKey.Backspace
  !event.ctrl && !event.alt && event.key.length == 1 && !event.key[0].isISOControl() -> ViewerKey.TextChar(event.key[0])
  else -> ViewerKey.Ignored
}

private fun mapNormalKeyName(key: String, shift: Boolean): ViewerKey = when {
  key == "Escape" -> ViewerKey.Escape
  key == "ArrowUp" || key == "k" -> ViewerKey.MoveUp
  key == "ArrowDown" || key == "j" -> ViewerKey.MoveDown
  key == "ArrowRight" || key == "l" || key == "Enter" || key == "\r" || key == "\n" -> ViewerKey.ExpandOrEnter
  key == "ArrowLeft" || key == "h" -> ViewerKey.Collapse
  key == "G" || (shift && key == "g") || key == "End" -> ViewerKey.JumpBottom
  key == "g" || key == "Home" -> ViewerKey.JumpTop
  key == "Tab" -> if (shift) ViewerKey.PrevTab else ViewerKey.NextTab
  key == "\t" -> ViewerKey.NextTab
  key == "[" || key == "PageUp" -> ViewerKey.ScrollInspectorUp
  key == "]" || key == "PageDown" -> ViewerKey.ScrollInspectorDown
  key == "/" -> ViewerKey.StartFilter
  key == "r" || key == "R" -> ViewerKey.Reload
  key == "q" || key == "Q" -> ViewerKey.Quit
  else -> tabKeyForDigit(key) ?: ViewerKey.Ignored
}

private fun tabKeyForDigit(key: String): ViewerKey? = when (key) {
  "1" -> ViewerKey.SelectTab(InspectorTab.OVERVIEW)
  "2" -> ViewerKey.SelectTab(InspectorTab.DEPENDENCIES)
  "3" -> ViewerKey.SelectTab(InspectorTab.PLUGINS)
  "4" -> ViewerKey.SelectTab(InspectorTab.EXTENSIONS)
  "5" -> ViewerKey.SelectTab(InspectorTab.TASKS)
  "6" -> ViewerKey.SelectTab(InspectorTab.GRAPH)
  else -> null
}

private class MordantRawTerminalSession(private val terminal: Terminal, private val rawScope: RawModeScope) :
  TerminalIoSession {
  init {
    terminal.rawPrint(ENTER_ALT_SCREEN)
  }

  override val width: Int
    get() = terminal.updateSize().width.coerceAtLeast(MIN_TERM_WIDTH)

  override val height: Int
    get() = terminal.updateSize().height.coerceAtLeast(MIN_TERM_HEIGHT)

  override fun readKey(filterMode: Boolean): ViewerKey {
    val event = runCatching { rawScope.readKeyOrNull(Duration.INFINITE) }.getOrNull() ?: return ViewerKey.Eof
    return mapKeyboardEvent(event, filterMode)
  }

  override fun writeFrame(ansiFrame: String) {
    terminal.rawPrint(HOME_CLEAR_PREFIX + ansiFrame + CLEAR_TO_END)
  }

  override fun close() {
    closeQuietly { terminal.rawPrint(EXIT_ALT_SCREEN) }
    closeQuietly { rawScope.close() }
  }
}

private class PosixDevTtySession(private val ttyFile: File) : TerminalIoSession {
  private val input: FileInputStream = FileInputStream(ttyFile)
  private val output: FileOutputStream = FileOutputStream(ttyFile)
  private val savedStty: String?
  private var closed: Boolean = false

  init {
    savedStty = runStty("-g")
    runStty("-icanon -echo min 0 time 1")
    writeRaw(ENTER_ALT_SCREEN)
  }

  override val width: Int
    get() = querySize().second.coerceAtLeast(MIN_TERM_WIDTH)

  override val height: Int
    get() = querySize().first.coerceAtLeast(MIN_TERM_HEIGHT)

  override fun readKey(filterMode: Boolean): ViewerKey {
    val first = readFirstByte() ?: return ViewerKey.Eof
    return when {
      first == ESC_BYTE -> decodeEscapeSequence()
      filterMode -> decodeFilterByte(first)
      else -> decodeNormalByte(first)
    }
  }

  override fun writeFrame(ansiFrame: String) {
    writeRaw(HOME_CLEAR_PREFIX + ansiFrame + CLEAR_TO_END)
  }

  override fun close() {
    closed = true
    closeQuietly { writeRaw(EXIT_ALT_SCREEN) }
    closeQuietly { runStty(savedStty ?: "sane") }
    closeQuietly { input.close() }
    closeQuietly { output.close() }
  }

  private fun readFirstByte(): Int? {
    while (!closed) {
      val b = runCatching { input.read() }.getOrElse { return null }
      if (b >= 0) return b
    }
    return null
  }

  private fun decodeEscapeSequence(): ViewerKey {
    val second = runCatching { input.read() }.getOrElse { -1 }
    if (second == -1) return ViewerKey.Escape
    if (second != '['.code && second != 'O'.code) {
      drainRemainingEscape()
      return ViewerKey.Ignored
    }
    val params = StringBuilder()
    var finalByte = -1
    repeat(MAX_ESC_BYTES) {
      val next = runCatching { input.read() }.getOrElse { -1 }
      if (next == -1) return ViewerKey.Ignored
      if (next in CSI_FINAL_MIN..CSI_FINAL_MAX) {
        finalByte = next
        return decodeCsiOrSs3(second.toChar(), params.toString(), finalByte.toChar())
      }
      params.append(next.toChar())
    }
    return ViewerKey.Ignored
  }

  private fun decodeCsiOrSs3(
    prefix: Char,
    params: String,
    finalChar: Char,
  ): ViewerKey = when {
    prefix == '[' && finalChar == 'A' -> ViewerKey.MoveUp
    prefix == '[' && finalChar == 'B' -> ViewerKey.MoveDown
    prefix == '[' && finalChar == 'C' -> ViewerKey.ExpandOrEnter
    prefix == '[' && finalChar == 'D' -> ViewerKey.Collapse
    prefix == '[' && finalChar == 'Z' -> ViewerKey.PrevTab
    prefix == '[' && finalChar == 'H' -> ViewerKey.JumpTop
    prefix == '[' && finalChar == 'F' -> ViewerKey.JumpBottom
    prefix == '[' && finalChar == '~' && params == "5" -> ViewerKey.ScrollInspectorUp
    prefix == '[' && finalChar == '~' && params == "6" -> ViewerKey.ScrollInspectorDown
    prefix == '[' && finalChar == '~' && (params == "1" || params == "7") -> ViewerKey.JumpTop
    prefix == '[' && finalChar == '~' && (params == "4" || params == "8") -> ViewerKey.JumpBottom
    else -> ViewerKey.Ignored
  }

  private fun drainRemainingEscape() {
    repeat(MAX_ESC_BYTES) {
      val b = runCatching { input.read() }.getOrElse { -1 }
      if (b == -1 || b in CSI_FINAL_MIN..CSI_FINAL_MAX) return
    }
  }

  private fun decodeFilterByte(first: Int): ViewerKey = when (first) {
    CR_BYTE, LF_BYTE -> ViewerKey.ExpandOrEnter
    BS_BYTE, DEL_BYTE -> ViewerKey.Backspace
    CTRL_C_BYTE -> ViewerKey.Quit
    else -> decodeUtf8Char(first)?.takeUnless { it.isISOControl() }?.let { ViewerKey.TextChar(it) } ?: ViewerKey.Ignored
  }

  private fun decodeNormalByte(first: Int): ViewerKey = when (first) {
    CTRL_C_BYTE -> ViewerKey.Quit
    CTRL_U_BYTE -> ViewerKey.ScrollInspectorUp
    CTRL_D_BYTE -> ViewerKey.ScrollInspectorDown
    CR_BYTE, LF_BYTE -> ViewerKey.ExpandOrEnter
    TAB_BYTE -> ViewerKey.NextTab
    else -> mapNormalKeyName(first.toChar().toString(), shift = false)
  }

  private fun decodeUtf8Char(first: Int): Char? {
    val extraBytes =
      when {
        first < UTF8_ONE_BYTE_LIMIT -> 0
        first and UTF8_TWO_BYTE_MASK == UTF8_TWO_BYTE_PREFIX -> 1
        first and UTF8_THREE_BYTE_MASK == UTF8_THREE_BYTE_PREFIX -> 2
        else -> return null
      }
    if (extraBytes == 0) return first.toChar()
    val bytes = ByteArray(extraBytes + 1)
    bytes[0] = first.toByte()
    for (idx in 1..extraBytes) {
      val next = runCatching { input.read() }.getOrElse { -1 }
      if (next == -1) return null
      bytes[idx] = next.toByte()
    }
    return String(bytes, StandardCharsets.UTF_8).firstOrNull()
  }

  private fun writeRaw(seq: String) {
    output.write(seq.toByteArray(StandardCharsets.UTF_8))
    output.flush()
  }

  private fun querySize(): Pair<Int, Int> {
    val sizeText = runStty("size") ?: return DEFAULT_HEIGHT to DEFAULT_WIDTH
    val parts = sizeText.split(Regex("\\s+"))
    val rows = parts.getOrNull(0)?.toIntOrNull() ?: DEFAULT_HEIGHT
    val cols = parts.getOrNull(1)?.toIntOrNull() ?: DEFAULT_WIDTH
    return rows to cols
  }

  private fun runStty(args: String): String? = runCatching {
    val proc =
      ProcessBuilder("sh", "-c", "stty $args < \"\$1\"", "--", ttyFile.absolutePath)
        .redirectErrorStream(true)
        .start()
    val out = proc.inputStream.bufferedReader().readText().trim()
    proc.waitFor()
    out.ifEmpty { null }
  }.getOrNull()
}

private fun closeQuietly(action: () -> Unit) {
  try {
    action()
  } catch (_: Exception) {
    // Best-effort cleanup during terminal session teardown.
  }
}

private const val ENTER_ALT_SCREEN: String = "\u001B[?1049h\u001B[?25l"
private const val EXIT_ALT_SCREEN: String = "\u001B[?25h\u001B[?1049l\u001B[0m"
private const val HOME_CLEAR_PREFIX: String = "\u001B[H"
private const val CLEAR_TO_END: String = "\u001B[J"
private const val ESC_BYTE: Int = 27
private const val CR_BYTE: Int = 13
private const val LF_BYTE: Int = 10
private const val TAB_BYTE: Int = 9
private const val BS_BYTE: Int = 8
private const val DEL_BYTE: Int = 127
private const val CTRL_C_BYTE: Int = 3
private const val CTRL_D_BYTE: Int = 4
private const val CTRL_U_BYTE: Int = 21
private const val CSI_FINAL_MIN: Int = 0x40
private const val CSI_FINAL_MAX: Int = 0x7E
private const val MAX_ESC_BYTES: Int = 16
private const val UTF8_ONE_BYTE_LIMIT: Int = 0x80
private const val UTF8_TWO_BYTE_MASK: Int = 0xE0
private const val UTF8_TWO_BYTE_PREFIX: Int = 0xC0
private const val UTF8_THREE_BYTE_MASK: Int = 0xF0
private const val UTF8_THREE_BYTE_PREFIX: Int = 0xE0
private const val MIN_TERM_WIDTH: Int = 40
private const val MIN_TERM_HEIGHT: Int = 12
private const val DEFAULT_WIDTH: Int = 100
private const val DEFAULT_HEIGHT: Int = 28
