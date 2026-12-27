package app.methos.pixelcamera.youtube

import app.methos.pixelcamera.quickaccess.instructionList
import app.methos.pixelcamera.quickaccess.methodRef
import app.methos.pixelcamera.shared.Constants.COMPATIBILITY_YOUTUBE
import app.morphe.patcher.extensions.InstructionExtensions.addInstructions
import app.morphe.patcher.patch.PatchException
import app.morphe.patcher.patch.bytecodePatch
import app.morphe.patcher.patch.resourcePatch
import com.android.tools.smali.dexlib2.iface.instruction.FiveRegisterInstruction
import com.android.tools.smali.dexlib2.iface.instruction.RegisterRangeInstruction
import org.w3c.dom.Element

/*
 * A home screen widget for YouTube: the thumbnail, title and channel of what is playing, with previous,
 * play/pause and next. Tap it to open YouTube.
 *
 * Battery: the widget has no update schedule and nothing polls or runs in the background. YouTube
 * reports what it plays through Android's MediaSession (the session behind its media notification);
 * the patch adds a call to the extension (youtube-extension, widget.PlayerWidget) right after each of
 * YouTube's calls to MediaSession.setMetadata, setPlaybackState and release. The extension redraws the
 * widget only when the video, the play state or the available buttons change (not for the playback
 * position), at most every 400 ms, and only if a widget is placed. The buttons use the session's own
 * controls in the app's process.
 */

private const val EXTENSION = "Lapp/methos/youtube/extension/widget/PlayerWidget;"
private const val PROVIDER = "app.methos.youtube.extension.widget.PlayerWidgetProvider"
private const val SESSION = "Landroid/media/session/MediaSession;"

private val LAYOUT = """
<?xml version="1.0" encoding="utf-8"?>
<LinearLayout xmlns:android="http://schemas.android.com/apk/res/android"
    android:id="@+id/morphe_widget_root"
    android:layout_width="match_parent"
    android:layout_height="match_parent"
    android:background="@drawable/morphe_widget_background"
    android:gravity="center_vertical"
    android:orientation="horizontal"
    android:padding="8dp">

    <ImageView
        android:id="@+id/morphe_widget_art"
        android:layout_width="wrap_content"
        android:layout_height="match_parent"
        android:adjustViewBounds="true"
        android:maxWidth="96dp"
        android:minWidth="48dp"
        android:scaleType="centerCrop"
        android:src="@drawable/morphe_widget_placeholder"
        android:contentDescription="Thumbnail" />

    <LinearLayout
        android:layout_width="0dp"
        android:layout_height="wrap_content"
        android:layout_weight="1"
        android:orientation="vertical"
        android:paddingStart="10dp"
        android:paddingEnd="4dp">

        <TextView
            android:id="@+id/morphe_widget_title"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:ellipsize="end"
            android:maxLines="2"
            android:text="YouTube"
            android:textColor="#FFFFFFFF"
            android:textSize="14sp"
            android:textStyle="bold" />

        <TextView
            android:id="@+id/morphe_widget_channel"
            android:layout_width="match_parent"
            android:layout_height="wrap_content"
            android:ellipsize="end"
            android:maxLines="1"
            android:text="Tap to open"
            android:textColor="#B3FFFFFF"
            android:textSize="12sp" />
    </LinearLayout>

    <ImageView
        android:id="@+id/morphe_widget_previous"
        android:layout_width="40dp"
        android:layout_height="40dp"
        android:background="@drawable/morphe_widget_button"
        android:padding="8dp"
        android:src="@drawable/morphe_widget_ic_previous"
        android:contentDescription="Previous" />

    <ImageView
        android:id="@+id/morphe_widget_play"
        android:layout_width="48dp"
        android:layout_height="48dp"
        android:background="@drawable/morphe_widget_button"
        android:padding="8dp"
        android:src="@drawable/morphe_widget_ic_play"
        android:contentDescription="Play" />

    <ImageView
        android:id="@+id/morphe_widget_next"
        android:layout_width="40dp"
        android:layout_height="40dp"
        android:background="@drawable/morphe_widget_button"
        android:padding="8dp"
        android:src="@drawable/morphe_widget_ic_next"
        android:contentDescription="Next" />
</LinearLayout>
""".trimIndent()

private val WIDGET_INFO = """
<?xml version="1.0" encoding="utf-8"?>
<appwidget-provider xmlns:android="http://schemas.android.com/apk/res/android"
    android:description="@string/morphe_player_widget_description"
    android:initialLayout="@layout/morphe_player_widget"
    android:previewLayout="@layout/morphe_player_widget"
    android:minWidth="250dp"
    android:minHeight="56dp"
    android:minResizeWidth="180dp"
    android:minResizeHeight="48dp"
    android:targetCellWidth="4"
    android:targetCellHeight="1"
    android:resizeMode="horizontal|vertical"
    android:updatePeriodMillis="0"
    android:widgetCategory="home_screen|keyguard" />
""".trimIndent()

private fun vector(path: String) = """
<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
    <path android:fillColor="#FFFFFFFF" android:pathData="$path" />
</vector>
""".trimIndent()

private val DRAWABLES = mapOf(
    "morphe_widget_ic_play" to vector("M8,5v14l11,-7z"),
    "morphe_widget_ic_pause" to vector("M6,19h4V5H6v14zM14,5v14h4V5h-4z"),
    "morphe_widget_ic_next" to vector("M6,18l8.5,-6L6,6v12zM16,6v12h2V6h-2z"),
    "morphe_widget_ic_previous" to vector("M6,6h2v12H6zM9.5,12l8.5,6V6z"),
    "morphe_widget_placeholder" to """
        <?xml version="1.0" encoding="utf-8"?>
        <vector xmlns:android="http://schemas.android.com/apk/res/android"
            android:width="48dp"
            android:height="48dp"
            android:viewportWidth="24"
            android:viewportHeight="24">
            <path android:fillColor="#FFFF0033" android:pathData="M21.6,7.2c-0.2,-0.9 -0.9,-1.6 -1.8,-1.8C18.2,5 12,5 12,5s-6.2,0 -7.8,0.4c-0.9,0.2 -1.6,0.9 -1.8,1.8C2,8.8 2,12 2,12s0,3.2 0.4,4.8c0.2,0.9 0.9,1.6 1.8,1.8C5.8,19 12,19 12,19s6.2,0 7.8,-0.4c0.9,-0.2 1.6,-0.9 1.8,-1.8C22,15.2 22,12 22,12S22,8.8 21.6,7.2z" />
            <path android:fillColor="#FFFFFFFF" android:pathData="M10,15l5.2,-3L10,9z" />
        </vector>
    """.trimIndent(),
    "morphe_widget_background" to """
        <?xml version="1.0" encoding="utf-8"?>
        <shape xmlns:android="http://schemas.android.com/apk/res/android" android:shape="rectangle">
            <solid android:color="#E6202124" />
            <corners android:radius="20dp" />
        </shape>
    """.trimIndent(),
    "morphe_widget_button" to """
        <?xml version="1.0" encoding="utf-8"?>
        <ripple xmlns:android="http://schemas.android.com/apk/res/android" android:color="#33FFFFFF">
            <item android:id="@android:id/mask">
                <shape android:shape="oval"><solid android:color="#FFFFFFFF" /></shape>
            </item>
        </ripple>
    """.trimIndent(),
)

private val playerWidgetResourcePatch = resourcePatch {
    execute {
        get("res/layout/morphe_player_widget.xml", true).apply { parentFile.mkdirs() }.writeText(LAYOUT)
        get("res/xml/morphe_player_widget_info.xml", true).apply { parentFile.mkdirs() }.writeText(WIDGET_INFO)
        DRAWABLES.forEach { (name, xml) ->
            get("res/drawable/$name.xml", true).apply { parentFile.mkdirs() }.writeText(xml)
        }

        document("res/values/strings.xml").use { strings ->
            strings.documentElement.appendChild(
                strings.createElement("string").apply {
                    setAttribute("name", "morphe_player_widget_description")
                    textContent = "What's playing, with play, pause, next and previous"
                },
            )
        }

        document("AndroidManifest.xml").use { manifest ->
            val application = manifest.getElementsByTagName("application").item(0) as? Element
                ?: throw PatchException("The manifest has no application element")
            application.appendChild(
                manifest.createElement("receiver").apply {
                    setAttribute("android:name", PROVIDER)
                    setAttribute("android:label", "YouTube player")
                    setAttribute("android:exported", "true")
                    appendChild(
                        manifest.createElement("intent-filter").apply {
                            appendChild(manifest.createElement("action").apply {
                                setAttribute("android:name", "android.appwidget.action.APPWIDGET_UPDATE")
                            })
                        },
                    )
                    appendChild(
                        manifest.createElement("meta-data").apply {
                            setAttribute("android:name", "android.appwidget.provider")
                            setAttribute("android:resource", "@xml/morphe_player_widget_info")
                        },
                    )
                },
            )
        }
    }
}

@Suppress("unused")
val youTubePlayerWidgetPatch = bytecodePatch(
    name = "Player widget",
    description = "Adds a battery-friendly home screen widget: what's playing, with previous, play/pause and " +
        "next. It updates only when the video or play state changes.",
) {
    compatibleWith(COMPATIBILITY_YOUTUBE)
    dependsOn(playerWidgetResourcePatch)
    extendWith("extensions/youtube.mpe")

    execute {
        val hooks = mapOf(
            "setMetadata(Landroid/media/MediaMetadata;)V" to
                "onMetadata($SESSION Landroid/media/MediaMetadata;)V",
            "setPlaybackState(Landroid/media/session/PlaybackState;)V" to
                "onPlaybackState($SESSION Landroid/media/session/PlaybackState;)V",
            "release()V" to "onRelease($SESSION)V",
        ).mapValues { (_, hook) -> "$EXTENSION->" + hook.replace(" ", "") }

        fun hookFor(instruction: com.android.tools.smali.dexlib2.iface.instruction.Instruction): String? {
            val ref = instruction.methodRef() ?: return null
            if (ref.definingClass != SESSION) return null
            return hooks[ref.name + ref.parameterTypes.joinToString("", "(", ")") + ref.returnType]
        }

        val found = mutableListOf<Pair<String, String>>()
        classDefForEach { classDef ->
            if (classDef.type.startsWith("Lapp/methos/")) return@classDefForEach
            classDef.methods.forEach { method ->
                if (method.instructionList().orEmpty().any { hookFor(it) != null }) {
                    found += classDef.type to (method.name + method.parameterTypes.joinToString("", "(", ")") + method.returnType)
                }
            }
        }
        val counts = mutableMapOf<String, Int>()
        found.distinct().forEach { (type, signature) ->
            val method = mutableClassDefBy(type).methods.first {
                it.name + it.parameterTypes.joinToString("", "(", ")") + it.returnType == signature
            }
            val instructions = method.instructionList()!!
            instructions.indices.reversed().forEach { index ->
                val instruction = instructions[index]
                val hook = hookFor(instruction) ?: return@forEach
                val call = when (instruction) {
                    is RegisterRangeInstruction -> {
                        val last = instruction.startRegister + instruction.registerCount - 1
                        "invoke-static/range {v${instruction.startRegister} .. v$last}, $hook"
                    }
                    is FiveRegisterInstruction -> {
                        val registers = listOf(instruction.registerC, instruction.registerD).take(instruction.registerCount)
                        "invoke-static {${registers.joinToString { "v$it" }}}, $hook"
                    }
                    else -> return@forEach
                }
                // After YouTube's own call (it returns nothing), with the same session and argument.
                method.addInstructions(index + 1, call)
                counts[hook.substringAfter("->").substringBefore("(")] =
                    (counts[hook.substringAfter("->").substringBefore("(")] ?: 0) + 1
            }
        }
        if ((counts["onMetadata"] ?: 0) == 0 || (counts["onPlaybackState"] ?: 0) == 0) {
            throw PatchException("Could not find where YouTube updates its media session: $counts")
        }
    }
}
