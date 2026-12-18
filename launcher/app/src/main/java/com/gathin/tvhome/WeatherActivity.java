package com.gathin.tvhome;

import android.app.Activity;
import android.app.AlertDialog;
import android.content.SharedPreferences;
import android.os.Bundle;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.ViewParent;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Calendar;
import java.util.List;
import java.util.Locale;

public class WeatherActivity extends Activity {

    private WeatherBackgroundView weatherBgView;
    private boolean reducedMotion;
    private boolean destroyed;

    private TextView weatherLocation;
    private TextView weatherUpdated;
    private View weatherRefresh;
    private ImageView weatherRefreshIcon;
    private ImageView weatherMainIcon;
    private TextView weatherMainTemp;
    private TextView weatherMainCondition;
    private TextView weatherFeelsLike;
    private TextView weatherHigh;
    private TextView weatherLow;
    private ImageView weatherAqiLeaf;
    private TextView weatherAqiValue;
    private TextView weatherAqiLabel;
    private TextView weatherAqiDescription;
    private TextView weatherHumidity;
    private TextView weatherWind;
    private TextView weatherPressure;
    private LinearLayout hourlyContainer;
    private LinearLayout dailyContainer;

    @Override
    protected void attachBaseContext(android.content.Context newBase) {
        super.attachBaseContext(LocaleContext.wrap(newBase));
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        reducedMotion = Config.isReducedMotion(this);
        setContentView(R.layout.activity_weather);
        SoundEffects.watch(this);

        weatherBgView = findViewById(R.id.weatherBgView);
        if (weatherBgView != null) {
            weatherBgView.setReducedMotion(reducedMotion);
            try {
                android.app.ActivityManager am = (android.app.ActivityManager) getSystemService(ACTIVITY_SERVICE);
                android.app.ActivityManager.MemoryInfo mi = new android.app.ActivityManager.MemoryInfo();
                if (am != null) {
                    am.getMemoryInfo(mi);
                    if (mi.totalMem <= 1610612736L) weatherBgView.setLowSpecMode(true);
                }
            } catch (Exception ignored) {
                // Keep the normal visual mode when device memory information is unavailable.
            }
        }
        weatherLocation = findViewById(R.id.weatherLocation);
        weatherUpdated = findViewById(R.id.weatherUpdated);
        weatherRefresh = findViewById(R.id.weatherRefresh);
        weatherRefreshIcon = findViewById(R.id.weatherRefreshIcon);
        weatherMainIcon = findViewById(R.id.weatherMainIcon);
        weatherMainTemp = findViewById(R.id.weatherMainTemp);
        weatherMainCondition = findViewById(R.id.weatherMainCondition);
        weatherFeelsLike = findViewById(R.id.weatherFeelsLike);
        weatherHigh = findViewById(R.id.weatherHigh);
        weatherLow = findViewById(R.id.weatherLow);
        weatherAqiLeaf = findViewById(R.id.weatherAqiLeaf);
        weatherAqiValue = findViewById(R.id.weatherAqiValue);
        weatherAqiLabel = findViewById(R.id.weatherAqiLabel);
        weatherAqiDescription = findViewById(R.id.weatherAqiDescription);
        weatherHumidity = findViewById(R.id.weatherHumidity);
        weatherWind = findViewById(R.id.weatherWind);
        weatherPressure = findViewById(R.id.weatherPressure);
        hourlyContainer = findViewById(R.id.hourlyContainer);
        dailyContainer = findViewById(R.id.dailyContainer);

        // Refresh is the one control of the header: it asks for fresh weather and air quality at once.
        weatherRefresh.setContentDescription(getString(R.string.weather_refresh_action));
        setupCardFocus(weatherRefresh);
        weatherRefresh.setOnClickListener(v -> {
            SoundEffects.playSelect();
            weatherUpdated.setText(R.string.weather_refreshing);
            if (!reducedMotion) {
                weatherRefreshIcon.animate().cancel();
                weatherRefreshIcon.setRotation(0f);
                weatherRefreshIcon.animate().rotation(360f).setDuration(700).start();
            }
            WeatherAirQuality.sync(this, this::refreshUiIfActive);
        });
        // Filled in once, by onResume, which always follows: filling it here too doubled the work before the
        // panel could first show.
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (weatherBgView != null) {
            weatherBgView.startAnimation();
        }
        refreshUiIfActive();
        WeatherAirQuality.syncIfDue(this, this::refreshUiIfActive);
    }

    @Override
    protected void onPause() {
        super.onPause();
        if (weatherBgView != null) {
            weatherBgView.stopAnimation();
        }
    }

    @Override
    protected void onDestroy() {
        destroyed = true;
        super.onDestroy();
    }

    private void refreshUiIfActive() {
        if (destroyed || isFinishing() || isDestroyed()) return;
        populateUi();
    }

    private void showLocationPickerDialog() {
        String activeRegion = AppLocationManager.getActiveRegion(this);
        CharSequence[] topOptions = new CharSequence[]{
                getString(R.string.weather_pick_city_station, activeRegion),
                getString(R.string.weather_change_asia_region),
                getString(R.string.weather_set_background_mood)
        };

        AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.Theme_TvHome_GlassDialog);
        builder.setTitle(R.string.weather_location_dialog_title);
        builder.setItems(topOptions, (dialog, which) -> {
            dialog.dismiss();
            if (which == 0) {
                showStationListDialog(activeRegion);
            } else if (which == 1) {
                showAsiaCountryDialog();
            } else {
                showWeatherAnimationPicker();
            }
        });
        builder.setNegativeButton(R.string.close_label, (dialog, which) -> dialog.dismiss());
        AlertDialog dialog = builder.create();
        dialog.show();
        SoundEffects.attach(dialog, false);
        TvDialogStyle.apply(dialog, this, 520, 0);
    }

    private void showWeatherAnimationPicker() {
        SharedPreferences p = getSharedPreferences("app_weather_prefs", MODE_PRIVATE);

        CharSequence[] conditions = new CharSequence[]{
                getString(R.string.weather_set_sunny),
                getString(R.string.weather_set_rain),
                getString(R.string.weather_set_storm),
                getString(R.string.weather_set_cloudy),
                getString(R.string.weather_set_night),
                getString(R.string.weather_restore_live)
        };

        AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.Theme_TvHome_GlassDialog);
        builder.setTitle(R.string.weather_mood_dialog_title);
        builder.setItems(conditions, (dialog, which) -> {
            dialog.dismiss();
            SharedPreferences.Editor ed = p.edit();
            if (which == 0) {
                ed.putString("atmosphere_mode", "SUNNY").apply();
                TvFeedback.show(this, getString(R.string.weather_mood_selected, getString(R.string.weather_condition_clear)), Toast.LENGTH_SHORT);
            } else if (which == 1) {
                ed.putString("atmosphere_mode", "RAIN").apply();
                TvFeedback.show(this, getString(R.string.weather_mood_selected, getString(R.string.weather_condition_rain)), Toast.LENGTH_SHORT);
            } else if (which == 2) {
                ed.putString("atmosphere_mode", "THUNDERSTORM").apply();
                TvFeedback.show(this, getString(R.string.weather_mood_selected, getString(R.string.weather_condition_storm)), Toast.LENGTH_SHORT);
            } else if (which == 3) {
                ed.putString("atmosphere_mode", "CLOUDY").apply();
                TvFeedback.show(this, getString(R.string.weather_mood_selected, getString(R.string.weather_condition_cloudy)), Toast.LENGTH_SHORT);
            } else if (which == 4) {
                ed.putString("atmosphere_mode", "NIGHT").apply();
                TvFeedback.show(this, getString(R.string.weather_mood_selected, getString(R.string.weather_condition_night)), Toast.LENGTH_SHORT);
            } else {
                ed.putString("atmosphere_mode", "AUTO").apply();
                TvFeedback.show(this, R.string.weather_mood_auto, Toast.LENGTH_SHORT);
            }
            populateUi();
        });
        builder.setNegativeButton(R.string.back_action, (dialog, which) -> dialog.dismiss());
        AlertDialog dialog = builder.create();
        dialog.show();
        SoundEffects.attach(dialog, false);
        TvDialogStyle.apply(dialog, this, 520, 0);
    }

    private void showAsiaCountryDialog() {
        final List<String> regions = AppLocationManager.getAvailableRegions();
        String activeRegion = AppLocationManager.getActiveRegion(this);
        int selectedIndex = 0;
        CharSequence[] items = new CharSequence[regions.size()];
        for (int i = 0; i < regions.size(); i++) {
            String r = regions.get(i);
            items[i] = r;
            if (r.equalsIgnoreCase(activeRegion)) {
                selectedIndex = i;
            }
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.Theme_TvHome_GlassDialog);
        builder.setTitle(R.string.weather_region_picker_title);
        builder.setSingleChoiceItems(items, selectedIndex, (dialog, which) -> {
            dialog.dismiss();
            String chosenRegion = regions.get(which);
            AppLocationManager.setActiveRegion(WeatherActivity.this, chosenRegion);
            TvFeedback.show(WeatherActivity.this, getString(R.string.weather_region_selected, chosenRegion), Toast.LENGTH_SHORT);
            showStationListDialog(chosenRegion);
        });
        builder.setNegativeButton(R.string.back_action, (dialog, which) -> dialog.dismiss());
        AlertDialog dialog = builder.create();
        dialog.show();
        SoundEffects.attach(dialog, false);
        TvDialogStyle.apply(dialog, this, 520, 0);
    }

    private void showStationListDialog(String region) {
        final List<AppLocationManager.Station> stations = AppLocationManager.getStationsForRegion(region);
        if (stations.isEmpty()) {
            TvFeedback.show(this, getString(R.string.weather_no_stations, region), Toast.LENGTH_SHORT);
            return;
        }

        String currentId = AppLocationManager.getStationId(this);
        int selectedIndex = 0;
        CharSequence[] items = new CharSequence[stations.size()];
        for (int i = 0; i < stations.size(); i++) {
            AppLocationManager.Station s = stations.get(i);
            items[i] = s.getDisplayName();
            if (s.id.equalsIgnoreCase(currentId)) {
                selectedIndex = i;
            }
        }

        AlertDialog.Builder builder = new AlertDialog.Builder(this, R.style.Theme_TvHome_GlassDialog);
        builder.setTitle(getString(R.string.weather_station_picker_title, region));
        builder.setSingleChoiceItems(items, selectedIndex, (dialog, which) -> {
            dialog.dismiss();
            AppLocationManager.Station picked = stations.get(which);
            AppLocationManager.setStation(WeatherActivity.this, picked);
            TvFeedback.show(WeatherActivity.this, getString(R.string.weather_syncing, picked.name), Toast.LENGTH_SHORT);
            WeatherAirQuality.sync(WeatherActivity.this, WeatherActivity.this::refreshUiIfActive);
        });
        builder.setNegativeButton(R.string.back_action, (dialog, which) -> dialog.dismiss());
        AlertDialog dialog = builder.create();
        dialog.show();
        SoundEffects.attach(dialog, false);
        TvDialogStyle.apply(dialog, this, 520, 0);
    }

    private void populateUi() {
        View previousFocus = getCurrentFocus();
        boolean hadFocus = previousFocus != null && previousFocus.hasFocus();
        String focusType = null;
        String focusKey = null;
        if (isInside(previousFocus, hourlyContainer)) {
            TextView label = previousFocus.findViewById(R.id.hourlyTime);
            focusType = "hourly";
            focusKey = label == null ? null : label.getText().toString();
        } else if (isInside(previousFocus, dailyContainer)) {
            TextView label = previousFocus.findViewById(R.id.dailyDay);
            focusType = "daily";
            focusKey = label == null ? null : label.getText().toString();
        }

        WeatherAirQuality.FullWeather w = WeatherAirQuality.getFullWeather(this);

        // The animated sky follows the weather (or the chosen mood), by day and by night.
        WeatherBackgroundView.ConditionType conditionType = determineCondition(w);
        if (weatherBgView != null) weatherBgView.setCondition(conditionType);

        // Header: the place and the time of the last update.
        Location.Zone chosen = Location.chosen(this);
        String neatLoc = AppLocationManager.getLocationName(this);
        if (neatLoc == null || neatLoc.trim().isEmpty()) neatLoc = (chosen != null) ? chosen.town : w.location;
        if (neatLoc == null || neatLoc.trim().isEmpty()) neatLoc = "Pagar Alam";
        neatLoc = neatLoc.substring(0, 1).toUpperCase(Locale.ROOT) + neatLoc.substring(1);
        weatherLocation.setText(neatLoc);
        String updated = clockTime(w.updatedTime);
        weatherUpdated.setText(updated == null ? sourceState(w.weatherAvailable, w.weatherStale,
                w.weatherRefreshFailed, w.networkAvailable, null) : getString(R.string.weather_updated_at, updated));

        // Now.
        boolean hasTemp = w.weatherAvailable && w.temp >= -100 && w.temp <= 100;
        weatherMainTemp.setText(hasTemp ? w.temp + "°C" : "—");
        weatherMainCondition.setText(w.condition == null || w.condition.isEmpty()
                ? getString(R.string.weather_data_unavailable) : w.condition);
        boolean night = conditionType == WeatherBackgroundView.ConditionType.NIGHT
                || (w.isDayAvailable && !w.isDay);
        weatherMainIcon.setImageResource(getIconDrawable(w.icon, night ? "23:00" : "12:00"));
        weatherFeelsLike.setText(w.weatherAvailable && w.apparentTemp >= -100 && w.apparentTemp <= 100 ? w.apparentTemp + "°C" : "—");
        boolean hasRange = w.weatherAvailable && w.highTemp >= -100 && w.lowTemp >= -100;
        weatherHigh.setText(hasRange ? arrow("▲ ", 0xFFFF5A5F, w.highTemp + "°C") : "—");
        weatherLow.setText(hasRange ? arrow("▼ ", 0xFF4FC3F7, w.lowTemp + "°C") : "—");
        View highLow = findViewById(R.id.weatherHighLow);
        if (highLow != null) {
            highLow.setContentDescription(hasRange
                    ? getString(R.string.weather_high_low_summary, w.highTemp, w.lowTemp) : null);
        }

        // Air quality, in the colour of its band.
        boolean hasAqi = w.aqi >= 0;
        weatherAqiValue.setText(hasAqi ? "AQI " + w.aqi : "AQI —");
        int band = hasAqi ? w.aqiColor : 0xFF9EABB8;
        weatherAqiLeaf.setImageTintList(android.content.res.ColorStateList.valueOf(band));
        android.graphics.drawable.GradientDrawable chip = new android.graphics.drawable.GradientDrawable();
        chip.setCornerRadius(12f * getResources().getDisplayMetrics().density);
        chip.setColor(band);
        weatherAqiLabel.setBackground(chip);
        weatherAqiLabel.setTextColor(readableOn(band));
        weatherAqiLabel.setText(hasAqi && w.aqiStatus != null ? w.aqiStatus : "—");
        weatherAqiDescription.setText(hasAqi ? aqiDescription(w.aqi) : getString(R.string.weather_data_unavailable));

        // Humidity, wind, pressure.
        weatherHumidity.setText(w.humidity >= 0 ? w.humidity + "%" : "—");
        weatherWind.setText(w.windSpeed >= 0 ? getString(R.string.weather_wind_value, w.windSpeed) : "—");
        weatherPressure.setText(w.pressure >= 0 ? w.pressure + " hPa" : "—");

        // The next three hours (the first entry is now, which the panel above already shows).
        hourlyContainer.removeAllViews();
        int firstHour = !w.hourly.isEmpty() && getString(R.string.now_label).equals(w.hourly.get(0).time) ? 1 : 0;
        for (int i = firstHour, shown = 0; i < w.hourly.size() && shown < 3; i++, shown++) {
            WeatherAirQuality.HourlyItem item = w.hourly.get(i);
            String time = hour24(item.time);
            View cell = forecastCell(time, item.icon, item.time,
                    item.temp >= -100 && item.temp <= 100 ? item.temp + "°C" : "—", R.id.hourlyTime, 16f);
            hourlyContainer.addView(cell, cellLp(shown, 10));
        }

        // Seven days.
        dailyContainer.removeAllViews();
        for (int i = 0; i < w.daily.size() && i < 7; i++) {
            WeatherAirQuality.DailyItem item = w.daily.get(i);
            boolean valid = item.minTemp >= -100 && item.maxTemp <= 100 && item.maxTemp >= item.minTemp;
            View cell = forecastCell(item.day, item.icon, "12:00",
                    valid ? item.maxTemp + "°/" + item.minTemp + "°" : "—", R.id.dailyDay, 13f);
            dailyContainer.addView(cell, cellLp(i, 6));
        }

        // The cursor stays where it was across a refresh; at first it rests on the next hour.
        View focusTarget = null;
        if ("hourly".equals(focusType)) focusTarget = findRowByText(hourlyContainer, R.id.hourlyTime, focusKey);
        else if ("daily".equals(focusType)) focusTarget = findRowByText(dailyContainer, R.id.dailyDay, focusKey);
        if (focusTarget == null && "hourly".equals(focusType) && hourlyContainer.getChildCount() > 0) {
            focusTarget = hourlyContainer.getChildAt(0);
        } else if (focusTarget == null && "daily".equals(focusType) && dailyContainer.getChildCount() > 0) {
            focusTarget = dailyContainer.getChildAt(0);
        }
        if (focusTarget != null) focusTarget.requestFocus();
        else if (!hadFocus && hourlyContainer.getChildCount() > 0) hourlyContainer.getChildAt(0).requestFocus();
        else if (!hadFocus) weatherRefresh.requestFocus();
    }

    /** One capsule of a forecast row: the label, the sky, the temperature. */
    private View forecastCell(String label, String icon, String timeForIcon, String temperature, int labelId,
                              float labelSp) {
        float d = getResources().getDisplayMetrics().density;
        LinearLayout cell = new LinearLayout(this);
        cell.setOrientation(LinearLayout.VERTICAL);
        cell.setGravity(android.view.Gravity.CENTER);
        cell.setBackgroundResource(R.drawable.weather_card_bg);
        cell.setPadding(0, Math.round(5 * d), 0, Math.round(5 * d));
        android.graphics.Typeface font = getResources().getFont(R.font.inter);
        TextView name = new TextView(this);
        name.setId(labelId);
        name.setText(label);
        name.setTextSize(labelSp - 2f);
        name.setTypeface(font, android.graphics.Typeface.NORMAL);
        name.setTextColor(0xFFFFFFFF);
        name.setSingleLine(true);
        name.setIncludeFontPadding(false);
        cell.addView(name);
        ImageView sky = new ImageView(this);
        sky.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        if (icon == null || icon.isEmpty()) sky.setVisibility(View.INVISIBLE);
        else sky.setImageResource(getIconDrawable(icon, timeForIcon));
        LinearLayout.LayoutParams skyLp = new LinearLayout.LayoutParams(Math.round(26 * d), Math.round(26 * d));
        skyLp.topMargin = Math.round(3 * d);
        skyLp.bottomMargin = Math.round(3 * d);
        cell.addView(sky, skyLp);
        TextView temp = new TextView(this);
        temp.setText(temperature);
        temp.setTextSize(labelSp - 1f);
        temp.setTypeface(font, android.graphics.Typeface.BOLD);
        temp.setTextColor(0xFFFFFFFF);
        temp.setSingleLine(true);
        temp.setIncludeFontPadding(false);
        cell.addView(temp);
        cell.setContentDescription(label + ", " + temperature);
        setupCardFocus(cell);
        return cell;
    }

    private LinearLayout.LayoutParams cellLp(int index, int gapDp) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.MATCH_PARENT, 1f);
        if (index > 0) lp.setMarginStart(Math.round(gapDp * getResources().getDisplayMetrics().density));
        return lp;
    }

    private static CharSequence arrow(String mark, int colour, String value) {
        android.text.SpannableString text = new android.text.SpannableString(mark + value);
        text.setSpan(new android.text.style.ForegroundColorSpan(colour), 0, mark.length(), 0);
        text.setSpan(new android.text.style.RelativeSizeSpan(0.7f), 0, mark.length(), 0);
        return text;
    }

    /** "4 PM" as "16:00"; anything else as it is. */
    static String hour24(String label) {
        if (label == null) return "";
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,2})\\s*([AaPp])[Mm]").matcher(label.trim());
        if (!m.matches()) return label;
        int hour = Integer.parseInt(m.group(1)) % 12;
        if (Character.toLowerCase(m.group(2).charAt(0)) == 'p') hour += 12;
        return String.format(Locale.ROOT, "%02d:00", hour);
    }

    /** "2026-12-19 15:00 Asia/Jakarta" as "15:00"; null when there is no time in it. */
    static String clockTime(String stamp) {
        if (stamp == null) return null;
        java.util.regex.Matcher m = java.util.regex.Pattern.compile("(\\d{1,2}:\\d{2})").matcher(stamp);
        return m.find() ? m.group(1) : null;
    }

    private String aqiDescription(int aqi) {
        if (aqi <= 50) return getString(R.string.weather_aqi_desc_good);
        if (aqi <= 100) return getString(R.string.weather_aqi_desc_moderate);
        if (aqi <= 150) return getString(R.string.weather_aqi_desc_sensitive);
        if (aqi <= 200) return getString(R.string.weather_aqi_desc_unhealthy);
        if (aqi <= 300) return getString(R.string.weather_aqi_desc_very_unhealthy);
        return getString(R.string.weather_aqi_desc_hazardous);
    }

    /** Dark words on a light band (green, yellow), white on a dark one (purple, maroon). */
    private static int readableOn(int colour) {
        double light = 0.2126 * android.graphics.Color.red(colour) + 0.7152 * android.graphics.Color.green(colour)
                + 0.0722 * android.graphics.Color.blue(colour);
        return light > 140 ? 0xFF101820 : 0xFFFFFFFF;
    }

    private boolean isInside(View candidate, ViewGroup parent) {
        if (candidate == null || parent == null) return false;
        View current = candidate;
        while (current != null) {
            if (current == parent) return true;
            ViewParent next = current.getParent();
            current = next instanceof View ? (View) next : null;
        }
        return false;
    }

    static View findRowByText(LinearLayout container, int textViewId, String value) {
        if (container == null || value == null) return null;
        for (int i = 0; i < container.getChildCount(); i++) {
            View row = container.getChildAt(i);
            TextView label = row.findViewById(textViewId);
            if (label != null && value.contentEquals(label.getText())) return row;
        }
        return null;
    }

    private String sourceState(boolean available, boolean stale, boolean failed,
                               boolean networkAvailable, String updatedTime) {
        String state;
        if (!available) {
            if (!networkAvailable) state = getString(R.string.weather_state_offline_unavailable);
            else if (failed) state = getString(R.string.weather_state_refresh_failed);
            else state = getString(R.string.weather_state_unavailable);
        } else if (!networkAvailable) {
            state = stale ? getString(R.string.weather_state_offline_stale)
                    : getString(R.string.weather_state_offline);
        } else if (stale && failed) {
            state = getString(R.string.weather_state_stale_failed);
        } else if (stale) {
            state = getString(R.string.weather_state_stale);
        } else if (failed) {
            state = getString(R.string.weather_state_refresh_failed);
        } else {
            state = getString(R.string.weather_state_current);
        }
        return updatedTime == null || updatedTime.isEmpty() || "—".equals(updatedTime)
                ? state : state + " · " + updatedTime;
    }

    private WeatherBackgroundView.ConditionType determineCondition(WeatherAirQuality.FullWeather w) {
        SharedPreferences p = getSharedPreferences("app_weather_prefs", MODE_PRIVATE);
        String mode = p.getString("atmosphere_mode", "AUTO");
        if ("SUNNY".equalsIgnoreCase(mode)) return WeatherBackgroundView.ConditionType.SUNNY;
        if ("RAIN".equalsIgnoreCase(mode)) return WeatherBackgroundView.ConditionType.RAIN;
        if ("THUNDERSTORM".equalsIgnoreCase(mode)) return WeatherBackgroundView.ConditionType.THUNDERSTORM;
        if ("CLOUDY".equalsIgnoreCase(mode)) return WeatherBackgroundView.ConditionType.CLOUDY;
        if ("NIGHT".equalsIgnoreCase(mode)) return WeatherBackgroundView.ConditionType.NIGHT;

        Calendar now = Calendar.getInstance();
        int hour = now.get(Calendar.HOUR_OF_DAY);
        boolean isNight = w.isDayAvailable ? !w.isDay : (hour < 7 || hour >= 19);

        String cond = (w.condition != null) ? w.condition.toLowerCase(Locale.ROOT) : "";
        String icon = (w.icon != null) ? w.icon : "";
        if (w.temp < -100 || cond.isEmpty() || cond.contains("unavailable")
                || cond.contains("tidak tersedia")) {
            return WeatherBackgroundView.ConditionType.CLOUDY;
        }

        // Thunderstorm codes: 95, 96, 99
        if (cond.contains("thunder") || cond.contains("storm") || cond.contains("ribut") || icon.contains("⛈")) {
            return WeatherBackgroundView.ConditionType.THUNDERSTORM;
        }

        // Real Rain: Heavy rain or showers (codes 61, 63, 65, 80, 81, 82)
        if (cond.contains("heavy") || cond.contains("lebat") || 
            (cond.contains("hujan") && !cond.contains("renyai")) || 
            (cond.contains("rain") && !cond.contains("drizzle") && !cond.contains("light"))) {
            return WeatherBackgroundView.ConditionType.RAIN;
        }

        // Night
        if (isNight) {
            return WeatherBackgroundView.ConditionType.NIGHT;
        }

        // Daytime: In Malaysia, if condition is trace drizzle or sunny or partly cloudy or clear
        // default to Sunny with radiant sky and sun lens flare!
        return WeatherBackgroundView.ConditionType.SUNNY;
    }

    private int getIconDrawable(String icon, String timeText) {
        boolean isNight = false;
        if (timeText != null) {
            String lower = timeText.trim().toLowerCase(Locale.ROOT);
            if ("now".equals(lower)) {
                int h = Calendar.getInstance().get(Calendar.HOUR_OF_DAY);
                isNight = (h < 7 || h >= 19);
            } else {
                try {
                    boolean isPm = lower.contains("pm");
                    boolean isAm = lower.contains("am");
                    String digits = lower.replaceAll("[^0-9]", "");
                    if (!digits.isEmpty()) {
                        int hourNum = Integer.parseInt(digits);
                        int hour24;
                        if (isPm) {
                            hour24 = (hourNum == 12) ? 12 : hourNum + 12;
                        } else if (isAm) {
                            hour24 = (hourNum == 12) ? 0 : hourNum;
                        } else {
                            hour24 = hourNum;
                        }
                        isNight = (hour24 < 7 || hour24 >= 19);
                    }
                } catch (Exception ignored) {
                }
            }
        }

        if (icon == null) return isNight ? R.drawable.wx_moon : R.drawable.wx_partly;
        if (icon.contains("☀")) return isNight ? R.drawable.wx_moon : R.drawable.wx_sun;
        if (icon.contains("⛅")) return isNight ? R.drawable.wx_partly_night : R.drawable.wx_partly;
        if (icon.contains("🌧")) return R.drawable.wx_rain;
        if (icon.contains("⛈")) return R.drawable.wx_storm;
        if (icon.contains("☁")) return R.drawable.wx_cloud;
        if (icon.contains("🌫")) return R.drawable.wx_fog;
        return isNight ? R.drawable.wx_moon : R.drawable.wx_partly;
    }

    private void setupFocusAnimation(View v, float scale) {
        // Keep the legacy parameter for existing call sites; DPAD focus is outline/elevation-only.
        v.setOnFocusChangeListener((view, hasFocus) -> {
            float elev = hasFocus ? 6f : 0f;
            if (reducedMotion) {
                view.animate().cancel();
                view.setTranslationZ(elev);
            } else {
                view.animate().translationZ(elev).setDuration(TvUiTokens.FOCUS_ANIMATION_MS).start();
            }
        });
    }

    private void setupCardFocus(View card) {
        if (card == null) return;
        card.setFocusable(true);
        card.setClickable(true);
        card.setOnFocusChangeListener((view, hasFocus) -> {
            float elev = hasFocus ? 6f : 0f;
            if (reducedMotion) {
                view.animate().cancel();
                view.setScaleX(1f);
                view.setScaleY(1f);
                view.setTranslationZ(elev);
            } else {
                view.animate().translationZ(elev).setDuration(120).start();
            }
        });
    }

    @Override
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            SoundEffects.playClose();
            finish();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }
}
