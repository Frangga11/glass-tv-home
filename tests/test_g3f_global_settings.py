from pathlib import Path
import re
import unittest


ROOT = Path(__file__).resolve().parents[1]


class GlobalSettingsSourceContractTest(unittest.TestCase):
    def test_seven_categories_are_named_in_both_languages(self):
        res = ROOT / "launcher/app/src/main/res"
        for folder, labels in {
            "values-id": ("Profil", "Layar Utama", "Tampilan", "Salat &amp; Lokasi", "Layar Siaga", "Perangkat TV", "Umum"),
            "values-en": ("Profile", "Home Screen", "Appearance", "Prayer &amp; Location", "StandBy", "TV Device", "General"),
        }.items():
            text = (res / folder / "strings.xml").read_text(encoding="utf-8")
            for name, label in zip(("profile", "home", "appearance", "prayer", "standby", "device", "general"), labels):
                with self.subTest(folder=folder, name=name):
                    self.assertIn('<string name="settings_tab_%s">%s</string>' % (name, label), text)

    def test_type_sizes_come_from_one_scale(self):
        """The popup's shell, rows and panes once mixed a dozen sizes between 10.5 and 28."""
        source = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/ModernSettingsDialog.java").read_text()
        popup = source[source.index("public static void show(MainActivity"):source.index("private static void clearHostReferences")]
        self.assertEqual(re.findall(r"setTextSize\((?!TvUiTokens\.SETTINGS_).*?\);", popup), [])
        self.assertNotRegex(popup, r"AppLanguage\.str")

    def test_global_settings_has_header_status_and_split_panes(self):
        source = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/ModernSettingsDialog.java").read_text()
        self.assertIn('brandTitle.setText(R.string.settings_brand)', source)
        self.assertIn("activity.getGlobalSettingsNetworkSummary()", source)
        self.assertIn("body.addView(leftCol, leftLp)", source)
        self.assertIn("body.addView(rightCol, rightLp)", source)

    def test_search_routes_to_control_and_focuses_it(self):
        source = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/ModernSettingsDialog.java").read_text()
        self.assertIn("buildSearchEntries(activity)", source)
        self.assertIn("findControlBySearchEntry(rightContent, selected)", source)
        self.assertIn("entry.id.equals(stableId)", source)
        self.assertIn('frame.setTag("profile.avatar.builtin." + idx)', source)
        self.assertIn('pRow.setTag("profile.profile." + p.id)', source)
        self.assertIn("target.requestFocus()", source)
        self.assertIn("R.string.search_keyword_required", source)
        self.assertNotIn("String[] keywords =", source)

    def test_search_catalog_uses_existing_control_labels_and_summaries(self):
        source = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/ModernSettingsDialog.java").read_text()
        for control_id in (
            "profile.child-mode", "profile.avatar.builtin.", "profile.profile.",
            "home.dock-orientation", "appearance.wallpaper-collection",
            "home.weather", "effects.glass", "prayer.azan", "standby.upload", "general.android-settings",
        ):
            with self.subTest(control_id=control_id):
                self.assertIn('"' + control_id + '"', source)

    def test_profile_identity_summary_follows_page_title(self):
        source = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/ModernSettingsDialog.java").read_text()
        profile = source[source.index("if (tab == TAB_PROFILE)"):source.index("} else if (tab == TAB_HOME_SCREEN)", source.index("if (tab == TAB_PROFILE)"))]
        title = profile.index("rightContent.addView(tvTitle);")
        summary = profile.index("rightContent.addView(profileSummary, 1, profileSummaryLp);")
        avatars = profile.index("rightContent.addView(tvAvatars);")
        self.assertLess(title, summary)
        self.assertLess(summary, avatars)

    def test_external_android_settings_return_refreshes_without_new_network_owner(self):
        main = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/MainActivity.java").read_text()
        settings = (ROOT / "launcher/app/src/main/java/com/gathin/tvhome/ModernSettingsDialog.java").read_text()
        self.assertIn("ModernSettingsDialog.onHostResumed(this)", main)
        self.assertIn("ModernSettingsDialog.onHostDestroyed(this)", main)
        self.assertIn("ModernSettingsDialog.refreshNetworkStatus(this)", main)
        self.assertIn("WeakReference<MainActivity> sSettingsHost", settings)
        self.assertIn("findControlByDescription(content, focusedDescription)", settings)
        self.assertIn("WeakReference<View> originFocus", settings)
        self.assertIn("origin.post(origin::requestFocus)", settings)
        self.assertIn("legacyFocusSignature(current)", settings)
        self.assertGreaterEqual(settings.count("summaryAvatar.setImageDrawable"), 3)
        self.assertIn("resolveLegacySidebarFocusPath(leftCol, searchBox", settings)
        self.assertIn("resolveLegacyRightFocusPath(rightContent, activeTab[0]", settings)


if __name__ == "__main__":
    unittest.main()
