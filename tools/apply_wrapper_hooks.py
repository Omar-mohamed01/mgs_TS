#!/usr/bin/env python3
"""Stage MGS:TS Android Wrapper files and apply resilient hooks into dolphin-src."""

import re
import shutil
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
DOLPHIN = ROOT / "dolphin-src"
ANDROID_MAIN = DOLPHIN / "Source/Android/app/src/main"


def stage_wrapper_files() -> None:
    wrapper_java = ROOT / "wrapper/android/java"
    if wrapper_java.exists():
        shutil.copytree(wrapper_java, ANDROID_MAIN / "java", dirs_exist_ok=True)

    wrapper_res = ROOT / "wrapper/android/res"
    if wrapper_res.exists():
        shutil.copytree(wrapper_res, ANDROID_MAIN / "res", dirs_exist_ok=True)

    riiv_dest = ANDROID_MAIN / "assets/Wrapper/Riivolution"
    riiv_dest.mkdir(parents=True, exist_ok=True)
    xml_src = ROOT / "localization/ggse01/GGSE_AR.xml"
    if xml_src.exists():
        shutil.copy2(xml_src, riiv_dest / "GGSE_AR.xml")
    ar_dir = ROOT / "localization/ggse01/GGSE_AR"
    if ar_dir.exists():
        shutil.copytree(ar_dir, riiv_dest / "GGSE_AR", dirs_exist_ok=True)


def generate_launch_helper() -> None:
    emu_kt = next(ANDROID_MAIN.rglob("EmulationActivity.kt"))
    src = emu_kt.read_text(encoding="utf-8")
    pkg_match = re.search(r"^package\s+([\w.]+)", src, re.M)
    emu_pkg = pkg_match.group(1) if pkg_match else "org.dolphinemu.dolphinemu.activities"

    helper = ANDROID_MAIN / "java/org/dolphinemu/dolphinemu/wrapper/WrapperLaunchHelper.kt"
    launches = re.findall(r"fun\s+launch\s*\(([^)]*)\)", src, re.S)
    params = next((p for p in launches if "Array<String>" in p), launches[0] if launches else "")
    path_arg = "arrayOf(discPath)" if "Array<String>" in params else "discPath"
    if "riivolution" in params.lower() or "Boolean" in params:
        call = f"EmulationActivity.launch(activity, {path_arg}, false)"
    else:
        call = f"EmulationActivity.launch(activity, {path_arg})"

    helper.write_text(
        f"""package org.dolphinemu.dolphinemu.wrapper

import androidx.fragment.app.FragmentActivity
import {emu_pkg}.EmulationActivity

object WrapperLaunchHelper {{
    fun launchGame(activity: FragmentActivity, discPath: String) {{
        {call}
    }}
}}
""",
        encoding="utf-8",
    )
    print(f"Generated WrapperLaunchHelper using {emu_pkg}.EmulationActivity -> {call}")


def generate_gpu_driver_helper() -> None:
    helper = ANDROID_MAIN / "java/org/dolphinemu/dolphinemu/wrapper/WrapperGpuDriverHelper.kt"
    settings_kt = next(ANDROID_MAIN.rglob("SettingsActivity.kt"), None)
    menutag_kt = next(ANDROID_MAIN.rglob("MenuTag.kt"), None)
    body = 'activity.startActivity(Intent(activity, MainActivity::class.java))'
    imports = [
        "import android.content.Intent",
        "import androidx.fragment.app.FragmentActivity",
        "import org.dolphinemu.dolphinemu.ui.main.MainActivity",
    ]
    if settings_kt and menutag_kt:
        s_src = settings_kt.read_text(encoding="utf-8")
        m_src = menutag_kt.read_text(encoding="utf-8")
        s_pkg = re.search(r"^package\s+([\w.]+)", s_src, re.M).group(1)
        m_pkg = re.search(r"^package\s+([\w.]+)", m_src, re.M).group(1)
        tag = "GPU_DRIVERS" if "GPU_DRIVERS" in m_src else ("GRAPHICS" if "GRAPHICS" in m_src else None)
        if tag and "fun launch(" in s_src:
            imports = [
                "import androidx.fragment.app.FragmentActivity",
                f"import {s_pkg}.SettingsActivity",
                f"import {m_pkg}.MenuTag",
            ]
            body = f"SettingsActivity.launch(activity, MenuTag.{tag})"

    helper.write_text(
        "package org.dolphinemu.dolphinemu.wrapper\n\n"
        + "\n".join(imports)
        + f"""

object WrapperGpuDriverHelper {{
    fun openGpuDriverSettings(activity: FragmentActivity) {{
        {body}
    }}
}}
""",
        encoding="utf-8",
    )
    print(f"Generated WrapperGpuDriverHelper -> {body}")


def patch_emulation_hud_toggle() -> None:
    emu_kt = next(ANDROID_MAIN.rglob("EmulationActivity.kt"), None)
    if not emu_kt:
        print("EmulationActivity.kt not found; skipping HUD toggle hook.")
        return

    src = emu_kt.read_text(encoding="utf-8")
    if "menu_wrapper_hud_mode" in src:
        print("EmulationActivity.kt already contains menu_wrapper_hud_mode.")
        return

    # 1. Locate emulation menu XML referenced in EmulationActivity.kt or fallback to menu_emulation*.xml
    menu_ref = re.search(r"R\.menu\.(menu_emulation\w*)", src)
    menu_name = menu_ref.group(1) if menu_ref else "menu_emulation"
    menu_xml = next((ANDROID_MAIN / "res").rglob(f"{menu_name}.xml"), None)
    if not menu_xml:
        menu_xml = next((ANDROID_MAIN / "res").rglob("menu_emulation*.xml"), None)

    if menu_xml and menu_xml.exists():
        m_src = menu_xml.read_text(encoding="utf-8")
        if "menu_wrapper_hud_mode" not in m_src and "</menu>" in m_src:
            item_xml = (
                '    <item\n'
                '        android:id="@+id/menu_wrapper_hud_mode"\n'
                '        android:title="HUD Mode: Dynamic" />\n'
            )
            m_src = m_src.replace("</menu>", item_xml + "</menu>", 1)
            menu_xml.write_text(m_src, encoding="utf-8")
            print(f"Injected menu_wrapper_hud_mode into {menu_xml.name}")

    # 2. Import WrapperHudHelper in EmulationActivity.kt
    if "import org.dolphinemu.dolphinemu.wrapper.WrapperHudHelper" not in src:
        src = re.sub(
            r"(^package\s+[\w.]+\s*\n)",
            r"\1\nimport org.dolphinemu.dolphinemu.wrapper.WrapperHudHelper\n",
            src,
            count=1,
            flags=re.M,
        )

    # 3. Sync menu item title when menu is prepared/created
    prep_match = re.search(
        r"(override\s+fun\s+on(?:PrepareOptionsMenu|CreateOptionsMenu)\s*\([^)]*\)[^{]*\{)",
        src,
    )
    if prep_match:
        insert_pos = prep_match.end()
        sync_stmt = (
            "\n        menu?.findItem(R.id.menu_wrapper_hud_mode)?.title = "
            "WrapperHudHelper.getMenuTitle(this)\n"
        )
        src = src[:insert_pos] + sync_stmt + src[insert_pos:]

    # 4. Handle click inside onNavigationItemSelected or onOptionsItemSelected
    when_match = re.search(
        r"(when\s*\(\s*item\.itemId\s*\)\s*\{)",
        src,
    )
    if when_match:
        w_pos = when_match.end()
        branch = (
            "\n            R.id.menu_wrapper_hud_mode -> {\n"
            "                WrapperHudHelper.toggleHudMode(this)\n"
            "                item.title = WrapperHudHelper.getMenuTitle(this)\n"
            "                return true\n"
            "            }\n"
        )
        src = src[:w_pos] + branch + src[w_pos:]
        emu_kt.write_text(src, encoding="utf-8")
        print("Patched EmulationActivity.kt with in-game Dynamic/Static HUD toggle.")
    else:
        print("Warning: Could not locate 'when (item.itemId)' in EmulationActivity.kt.")


def patch_manifest() -> None:
    manifest = ANDROID_MAIN / "AndroidManifest.xml"
    src = manifest.read_text(encoding="utf-8")

    src = re.sub(r'android:label="[^"]*"', 'android:label="MGS"', src, count=1)
    src = re.sub(r'android:icon="[^"]*"', 'android:icon="@drawable/ic_mgs_launcher"', src, count=1)
    if 'android:roundIcon="' in src:
        src = re.sub(r'android:roundIcon="[^"]*"', 'android:roundIcon="@drawable/ic_mgs_launcher"', src, count=1)

    if "WrapperLauncherActivity" not in src:
        launcher_filter = re.search(
            r'(<intent-filter>\s*<action android:name="android\.intent\.action\.MAIN"\s*/>\s*<category android:name="android\.intent\.category\.LAUNCHER"\s*/>\s*</intent-filter>)',
            src,
            re.S,
        )
        if launcher_filter:
            filter_xml = launcher_filter.group(1)
            src = src.replace(filter_xml, "", 1)
        else:
            filter_xml = (
                '<intent-filter>'
                '<action android:name="android.intent.action.MAIN" />'
                '<category android:name="android.intent.category.LAUNCHER" />'
                '</intent-filter>'
            )

        wrapper_activity = (
            '\n        <activity\n'
            '            android:name="org.dolphinemu.dolphinemu.wrapper.WrapperLauncherActivity"\n'
            '            android:label="MGS"\n'
            '            android:exported="true"\n'
            '            android:theme="@style/Theme.AppCompat.NoActionBar">\n'
            f'            {filter_xml}\n'
            '        </activity>\n'
        )
        src = src.replace("</application>", wrapper_activity + "    </application>", 1)

    manifest.write_text(src, encoding="utf-8")
    print("Patched AndroidManifest.xml: label=MGS, icon=@drawable/ic_mgs_launcher, Theme.AppCompat.NoActionBar.")


def patch_exi_ipl_log() -> None:
    ipl_cpp = DOLPHIN / "Source/Core/Core/HW/EXI/EXI_DeviceIPL.cpp"
    if not ipl_cpp.exists():
        return
    src = ipl_cpp.read_text(encoding="utf-8")
    if "MGS_TS_FONT_DIAG" in src:
        return
    target = 'LoadFileToIPL(File::GetSysDirectory() + GC_SYS_DIR + DIR_SEP + "font_japanese.bin"'
    if target in src:
        idx = src.find(";", src.find(target)) + 1
        diag = (
            '\n  NOTICE_LOG_FMT(EXPANSIONINTERFACE, '
            '"MGS_TS_FONT_DIAG: font_japanese path={} first8={:02x}{:02x}{:02x}{:02x}{:02x}{:02x}{:02x}{:02x}", '
            'File::GetSysDirectory() + GC_SYS_DIR + DIR_SEP + "font_japanese.bin", '
            'm_ipl[0x1aff00], m_ipl[0x1aff01], m_ipl[0x1aff02], m_ipl[0x1aff03], '
            'm_ipl[0x1aff04], m_ipl[0x1aff05], m_ipl[0x1aff06], m_ipl[0x1aff07]);\n'
        )
        src = src[:idx] + diag + src[idx:]
        ipl_cpp.write_text(src, encoding="utf-8")
        print("Injected MGS_TS_FONT_DIAG into EXI_DeviceIPL.cpp.")


def main() -> None:
    stage_wrapper_files()
    generate_launch_helper()
    generate_gpu_driver_helper()
    patch_emulation_hud_toggle()
    patch_manifest()
    patch_exi_ipl_log()


if __name__ == "__main__":
    main()
