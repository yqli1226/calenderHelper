package com.arclearn.calendarhelper.core.domain.user.vo.userPreference;

import java.text.DecimalFormat;
import java.text.NumberFormat;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.Objects;

/**
 * 值对象：本地化设置
 * 处理语言、地区、时区格式等本地化偏好
 */
public final class LocaleSettings {
    private final String language;
    private final String country;
    private final String variant;
    private final String dateFormat;
    private final String timeFormat;
    private final String numberFormat;
    private final String currency;
    private final boolean use24HourClock;

    // 私有构造函数
    private LocaleSettings(String language,
                           String country,
                           String variant,
                           String dateFormat,
                           String timeFormat,
                           String numberFormat,
                           String currency,
                           boolean use24HourClock) {
        this.language = validateLanguage(language);
        this.country = country != null ? country.toUpperCase() : "";
        this.variant = variant;
        this.dateFormat = validateDateFormat(dateFormat);
        this.timeFormat = validateTimeFormat(timeFormat);
        this.numberFormat = validateNumberFormat(numberFormat);
        this.currency = validateCurrency(currency);
        this.use24HourClock = use24HourClock;
    }

    // ============ 验证方法 ============

    private String validateLanguage(String language) {
        if (language == null || language.trim().isEmpty()) {
            return "en";
        }
        if (language.length() != 2 && language.length() != 3) {
            throw new IllegalArgumentException("Language code must be 2 or 3 characters");
        }
        return language.toLowerCase();
    }

    private String validateDateFormat(String dateFormat) {
        if (dateFormat == null || dateFormat.trim().isEmpty()) {
            return "yyyy-MM-dd";
        }
        // 简单的格式验证
        if (!dateFormat.matches("^[yMd/\\-\\. ]+$")) {
            throw new IllegalArgumentException("Invalid date format: " + dateFormat);
        }
        return dateFormat;
    }

    private String validateTimeFormat(String timeFormat) {
        if (timeFormat == null || timeFormat.trim().isEmpty()) {
            return "HH:mm";
        }
        if (!timeFormat.matches("^[Hhm:/ ]+$")) {
            throw new IllegalArgumentException("Invalid time format: " + timeFormat);
        }
        return timeFormat;
    }

    private String validateNumberFormat(String numberFormat) {
        if (numberFormat == null || numberFormat.trim().isEmpty()) {
            return "#,##0.###";
        }
        return numberFormat;
    }

    private String validateCurrency(String currency) {
        if (currency == null || currency.trim().isEmpty()) {
            return "USD";
        }
        if (currency.length() != 3) {
            throw new IllegalArgumentException("Currency code must be 3 characters (ISO 4217)");
        }
        return currency.toUpperCase();
    }

    // ============ 工厂方法 ============

    /**
     * 创建默认本地化设置
     * 英语，美国，ISO格式
     */
    public static LocaleSettings createDefault() {
        return new LocaleSettings(
                "en",
                "US",
                "",
                "yyyy-MM-dd",
                "HH:mm",
                "#,##0.###",
                "USD",
                true
        );
    }

    /**
     * 从Locale对象创建
     */
    public static LocaleSettings fromLocale(Locale locale) {
        return new LocaleSettings(
                locale.getLanguage(),
                locale.getCountry(),
                locale.getVariant(),
                getDefaultDateFormatForLocale(locale),
                getDefaultTimeFormatForLocale(locale),
                getDefaultNumberFormatForLocale(locale),
                getDefaultCurrencyForLocale(locale),
                is24HourClockForLocale(locale)
        );
    }

    private static String getDefaultDateFormatForLocale(Locale locale) {
        // 简化实现，实际中应该根据locale返回合适的格式
        if ("en".equals(locale.getLanguage())) {
            if ("US".equals(locale.getCountry())) {
                return "MM/dd/yyyy";
            } else {
                return "dd/MM/yyyy";
            }
        } else if ("zh".equals(locale.getLanguage())) {
            return "yyyy年MM月dd日";
        } else {
            return "yyyy-MM-dd";
        }
    }

    private static String getDefaultTimeFormatForLocale(Locale locale) {
        // 简化实现
        if ("en".equals(locale.getLanguage()) && "US".equals(locale.getCountry())) {
            return "h:mm a";
        } else {
            return "HH:mm";
        }
    }

    private static String getDefaultNumberFormatForLocale(Locale locale) {
        // 简化实现
        if ("en".equals(locale.getLanguage()) && "US".equals(locale.getCountry())) {
            return "#,##0.###";
        } else if ("de".equals(locale.getLanguage())) {
            return "#.##0,###";
        } else {
            return "#,##0.###";
        }
    }

    private static String getDefaultCurrencyForLocale(Locale locale) {
        // 简化实现，实际应该根据locale返回正确的货币
        if ("en".equals(locale.getLanguage())) {
            if ("US".equals(locale.getCountry())) return "USD";
            if ("GB".equals(locale.getCountry())) return "GBP";
        } else if ("zh".equals(locale.getLanguage())) {
            if ("CN".equals(locale.getCountry())) return "CNY";
        } else if ("ja".equals(locale.getLanguage())) {
            return "JPY";
        }
        return "USD";
    }

    private static boolean is24HourClockForLocale(Locale locale) {
        // 简化实现，美国使用12小时制，其他地区使用24小时制
        return !("en".equals(locale.getLanguage()) && "US".equals(locale.getCountry()));
    }

    /**
     * 从语言标签创建（如 zh-CN, en-US）
     */
    public static LocaleSettings fromLanguageTag(String languageTag) {
        Locale locale = Locale.forLanguageTag(languageTag);
        return fromLocale(locale);
    }

    // ============ 更新方法 ============

    public LocaleSettings withLanguage(String newLanguage) {
        return new LocaleSettings(
                newLanguage,
                this.country,
                this.variant,
                this.dateFormat,
                this.timeFormat,
                this.numberFormat,
                this.currency,
                this.use24HourClock
        );
    }

    public LocaleSettings withCountry(String newCountry) {
        return new LocaleSettings(
                this.language,
                newCountry,
                this.variant,
                this.dateFormat,
                this.timeFormat,
                this.numberFormat,
                this.currency,
                this.use24HourClock
        );
    }

    public LocaleSettings withVariant(String newVariant) {
        return new LocaleSettings(
                this.language,
                this.country,
                newVariant,
                this.dateFormat,
                this.timeFormat,
                this.numberFormat,
                this.currency,
                this.use24HourClock
        );
    }

    public LocaleSettings withDateFormat(String newDateFormat) {
        return new LocaleSettings(
                this.language,
                this.country,
                this.variant,
                newDateFormat,
                this.timeFormat,
                this.numberFormat,
                this.currency,
                this.use24HourClock
        );
    }

    public LocaleSettings withTimeFormat(String newTimeFormat) {
        return new LocaleSettings(
                this.language,
                this.country,
                this.variant,
                this.dateFormat,
                newTimeFormat,
                this.numberFormat,
                this.currency,
                this.use24HourClock
        );
    }

    public LocaleSettings with24HourClock(boolean use24Hour) {
        return new LocaleSettings(
                this.language,
                this.country,
                this.variant,
                this.dateFormat,
                this.timeFormat,
                this.numberFormat,
                this.currency,
                use24Hour
        );
    }

    public LocaleSettings withCurrency(String newCurrency) {
        return new LocaleSettings(
                this.language,
                this.country,
                this.variant,
                this.dateFormat,
                this.timeFormat,
                this.numberFormat,
                newCurrency,
                this.use24HourClock
        );
    }

    public LocaleSettings withNumberFormat(String newNumberFormat) {
        return new LocaleSettings(
                this.language,
                this.country,
                this.variant,
                this.dateFormat,
                this.timeFormat,
                newNumberFormat,
                this.currency,
                this.use24HourClock
        );
    }

    // ============ 业务方法 ============

    public Locale toLocale() {
        if (variant != null && !variant.isEmpty()) {
            return new Locale(language, country, variant);
        } else if (country != null && !country.isEmpty()) {
            return new Locale(language, country);
        } else {
            return new Locale(language);
        }
    }

    public String toLanguageTag() {
        return toLocale().toLanguageTag();
    }

    /**
     * 获取完整的本地化标识
     */
    public String getFullLocale() {
        StringBuilder sb = new StringBuilder(language);
        if (!country.isEmpty()) {
            sb.append("-").append(country);
        }
        if (variant != null && !variant.isEmpty()) {
            sb.append("-").append(variant);
        }
        return sb.toString();
    }

    /**
     * 格式化日期时间
     */
    public String formatDateTime(LocalDateTime dateTime) {
        DateTimeFormatter formatter = DateTimeFormatter.ofPattern(
                dateFormat + " " + timeFormat, toLocale());
        return dateTime.format(formatter);
    }

    /**
     * 格式化数字
     */
    public String formatNumber(Number number) {
        NumberFormat format = NumberFormat.getInstance(toLocale());
        if (format instanceof DecimalFormat) {
            ((DecimalFormat) format).applyPattern(numberFormat);
        }
        return format.format(number);
    }

    // ============ Getters ============

    public String getLanguage() { return language; }
    public String getCountry() { return country; }
    public String getVariant() { return variant; }
    public String getDateFormat() { return dateFormat; }
    public String getTimeFormat() { return timeFormat; }
    public String getNumberFormat() { return numberFormat; }
    public String getCurrency() { return currency; }
    public boolean isUse24HourClock() { return use24HourClock; }

    // ============ 值对象相等性 ============

    @Override
    public boolean equals(Object o) {
        if (this == o) return true;
        if (o == null || getClass() != o.getClass()) return false;

        LocaleSettings that = (LocaleSettings) o;
        return use24HourClock == that.use24HourClock &&
                Objects.equals(language, that.language) &&
                Objects.equals(country, that.country) &&
                Objects.equals(variant, that.variant) &&
                Objects.equals(dateFormat, that.dateFormat) &&
                Objects.equals(timeFormat, that.timeFormat) &&
                Objects.equals(numberFormat, that.numberFormat) &&
                Objects.equals(currency, that.currency);
    }

    @Override
    public int hashCode() {
        return Objects.hash(language, country, variant, dateFormat,
                timeFormat, numberFormat, currency, use24HourClock);
    }

    @Override
    public String toString() {
        return "LocaleSettings{" +
                "language='" + language + '\'' +
                ", country='" + country + '\'' +
                ", variant='" + variant + '\'' +
                ", dateFormat='" + dateFormat + '\'' +
                ", timeFormat='" + timeFormat + '\'' +
                ", numberFormat='" + numberFormat + '\'' +
                ", currency='" + currency + '\'' +
                ", use24HourClock=" + use24HourClock +
                '}';
    }
}