// Keep the embedded module SDK-only.
// ignore: deprecated_member_use
import 'package:flutter/material.dart';

/// Corner and inset values shared with Android's CloverRadii.
abstract final class CloverRadii {
  static const card = 20.0;
  static const cardInnerPadding = 8.0;
  static const nested = card - cardInnerPadding;
  static const segmentedOuter = 14.0;
  static const segmentedPadding = 4.0;
  static const segmentedInner = segmentedOuter - segmentedPadding;
  static const media = 16.0;
  static const chip = 8.0;
  static const sheet = 24.0;
  static const composerPill = 28.0;
  static const pill = 999.0;
  static const hairline = 0.5;
}

const cloverSans = 'sans-serif';
const cloverWenKai = 'packages/luckyagent_android_fonts/CloverWenKai';

/// Reading typography follows the host's font preference.
class CloverProse {
  const CloverProse([this.family = cloverWenKai]);

  factory CloverProse.fromPreference(Object? preference) => CloverProse(
        switch (preference?.toString().trim().toLowerCase()) {
          'serif' => 'serif',
          'mono' => 'monospace',
          'sans' => cloverSans,
          _ => cloverWenKai,
        },
      );

  final String family;

  bool get _isWenKai => family == cloverWenKai;

  TextStyle get body => _type(
      16, _isWenKai ? 26.5 : 25, FontWeight.w400, _isWenKai ? .2 : 0, family);
  TextStyle get compact => _type(
      14, _isWenKai ? 22 : 21, FontWeight.w400, _isWenKai ? .15 : 0, family);
  TextStyle get code => _type(13, 20).copyWith(fontFamily: 'monospace');

  TextStyle heading(int level) => switch (level) {
        1 => _type(20, _isWenKai ? 29 : 27, FontWeight.w600, _isWenKai ? .1 : 0,
            family),
        2 => _type(17, _isWenKai ? 25 : 23, FontWeight.w600, _isWenKai ? .1 : 0,
            family),
        _ => _type(15, _isWenKai ? 22 : 21, FontWeight.w500, 0, family),
      };
}

typedef CloverTones = ({
  Color accentHover,
  Color leaf,
  Color warning,
  Color userBubble,
  Color onUserBubble,
  Color codeBg,
  Color codeFg,
  Color codeBorder,
});

const _lightTones = (
  accentHover: Color(0xff28681e),
  leaf: Color(0xff9dc74b),
  warning: Color(0xff8a5818),
  userBubble: Color(0xffe9efd9),
  onUserBubble: Color(0xff161811),
  codeBg: Color(0xff1e211a),
  codeFg: Color(0xffe8ebdc),
  codeBorder: Color(0xff34382d),
);

Color _color(Map snapshot, String name, Color fallback) =>
    switch (snapshot[name]) {
      final int value => Color(value),
      _ => fallback,
    };

class CloverAppearance extends ThemeExtension<CloverAppearance> {
  const CloverAppearance({
    this.wallpaper = false,
    this.chromeOpacity = .62,
    this.cardOpacity = .82,
    this.drawerOpacity = .90,
    this.prose = const CloverProse(),
    this.tones = _lightTones,
    this.reduceMotion = false,
    this.radialGlow = true,
  });

  factory CloverAppearance.fromSnapshot(Map snapshot) {
    double opacity(String name, int fallback) =>
        ((snapshot[name] as num? ?? fallback).clamp(0, 100) / 100).toDouble();
    final dark = snapshot['dark'] == true;
    Color tone(String key, Color light, int darkValue) =>
        _color(snapshot, key, dark ? Color(darkValue) : light);
    return CloverAppearance(
      wallpaper: snapshot['wallpaper'] == true,
      chromeOpacity: opacity('chromeOpacity', 62),
      cardOpacity: opacity('cardOpacity', 82),
      drawerOpacity: opacity('drawerOpacity', 90),
      prose: CloverProse.fromPreference(snapshot['fontFamily']),
      tones: (
        accentHover: tone('accentHover', _lightTones.accentHover, 0xffb2dc6b),
        leaf: _color(snapshot, 'leaf', _lightTones.leaf),
        warning: tone('warning', _lightTones.warning, 0xffe8ae63),
        userBubble: tone('userBubble', _lightTones.userBubble, 0xff2d3425),
        onUserBubble: tone(
          'onUserBubble',
          _lightTones.onUserBubble,
          0xffecefdf,
        ),
        codeBg: tone('codeBg', _lightTones.codeBg, 0xff141511),
        codeFg: tone('codeFg', _lightTones.codeFg, 0xffecefdf),
        codeBorder: tone('codeBorder', _lightTones.codeBorder, 0xff34362e),
      ),
      reduceMotion: snapshot['reduceMotion'] == true,
      radialGlow: snapshot['cloverRadialGlow'] != false,
    );
  }

  final bool wallpaper;
  final double chromeOpacity;
  final double cardOpacity;
  final double drawerOpacity;
  final CloverProse prose;
  final CloverTones tones;
  final bool reduceMotion;
  final bool radialGlow;

  @override
  bool operator ==(Object other) =>
      other is CloverAppearance &&
      other.wallpaper == wallpaper &&
      other.chromeOpacity == chromeOpacity &&
      other.cardOpacity == cardOpacity &&
      other.drawerOpacity == drawerOpacity &&
      other.prose.family == prose.family &&
      other.tones == tones &&
      other.reduceMotion == reduceMotion &&
      other.radialGlow == radialGlow;

  @override
  int get hashCode => Object.hash(
        wallpaper,
        chromeOpacity,
        cardOpacity,
        drawerOpacity,
        prose.family,
        tones,
        reduceMotion,
        radialGlow,
      );

  static CloverAppearance of(BuildContext context) =>
      Theme.of(context).extension<CloverAppearance>() ??
      const CloverAppearance();

  @override
  CloverAppearance copyWith({
    bool? wallpaper,
    double? chromeOpacity,
    double? cardOpacity,
    double? drawerOpacity,
    CloverProse? prose,
    CloverTones? tones,
    bool? reduceMotion,
    bool? radialGlow,
  }) =>
      CloverAppearance(
        wallpaper: wallpaper ?? this.wallpaper,
        chromeOpacity: chromeOpacity ?? this.chromeOpacity,
        cardOpacity: cardOpacity ?? this.cardOpacity,
        drawerOpacity: drawerOpacity ?? this.drawerOpacity,
        prose: prose ?? this.prose,
        tones: tones ?? this.tones,
        reduceMotion: reduceMotion ?? this.reduceMotion,
        radialGlow: radialGlow ?? this.radialGlow,
      );

  @override
  CloverAppearance lerp(CloverAppearance? other, double t) {
    if (other == null) return this;
    double blend(double a, double b) => a + (b - a) * t;
    return (t < .5 ? this : other).copyWith(
      chromeOpacity: blend(chromeOpacity, other.chromeOpacity),
      cardOpacity: blend(cardOpacity, other.cardOpacity),
      drawerOpacity: blend(drawerOpacity, other.drawerOpacity),
    );
  }
}

TextStyle _type(
  double point,
  double line, [
  FontWeight weight = FontWeight.w400,
  double tracking = 0,
  String family = cloverSans,
]) =>
    TextStyle(
      fontFamily: family,
      fontSize: point,
      height: line / point,
      fontWeight: weight,
      letterSpacing: tracking,
      leadingDistribution: TextLeadingDistribution.even,
    );

TextStyle? cloverNumeric(TextStyle? style) =>
    style?.copyWith(fontFeatures: const [FontFeature.tabularFigures()]);

ThemeData cloverTheme(Map appearance) {
  final cloverAppearance = CloverAppearance.fromSnapshot(appearance);
  final isWenKai = cloverAppearance.prose.family == cloverWenKai;
  final uiFamily = isWenKai ? cloverWenKai : cloverSans;
  final dark = appearance['dark'] == true;
  Color color(String key, int light, int darkValue) =>
      _color(appearance, key, Color(dark ? darkValue : light));
  final primary = color('primary', 0xff307a24, 0xff9fce53);
  final onPrimary = color('onPrimary', 0xffffffff, 0xff16190f);
  final primaryContainer = color('primaryContainer', 0xffe9efd9, 0xff314029);
  final onPrimaryContainer = color(
    'onPrimaryContainer',
    0xff16190f,
    0xffecefdf,
  );
  final background = color('background', 0xfff9faf4, 0xff1a1b16);
  final surface = color('surface', 0xffffffff, 0xff2b2c26);
  final surfaceContainer = _color(
    appearance,
    'surfaceContainer',
    color('surfaceVariant', 0xfff0f3e7, 0xff23241e),
  );
  final error = color('error', 0xffaf373d, 0xffed7d7b);
  final colors = ColorScheme.fromSeed(
    seedColor: primary,
    brightness: dark ? Brightness.dark : Brightness.light,
  ).copyWith(
    primary: primary,
    onPrimary: onPrimary,
    primaryContainer: primaryContainer,
    onPrimaryContainer: onPrimaryContainer,
    secondary: primary,
    onSecondary: onPrimary,
    secondaryContainer: primaryContainer,
    onSecondaryContainer: onPrimaryContainer,
    tertiary: color('tertiary', 0xff296d9c, 0xff75b8e6),
    onTertiary: color('onTertiary', 0xffffffff, 0xff0b1922),
    tertiaryContainer: color('tertiaryContainer', 0xffe7f0f7, 0xff223544),
    onTertiaryContainer: color(
      'onTertiaryContainer',
      0xff161811,
      0xffecefdf,
    ),
    outline: color('outline', 0xff7f8273, 0xff7d8171),
    outlineVariant: color('outlineVariant', 0xffe0e5d2, 0xff3c3e35),
    surface: surface,
    surfaceTint: primary,
    surfaceContainerLowest: color(
      'surfaceContainerLowest',
      0xffffffff,
      0xff141511,
    ),
    surfaceContainerLow: color(
      'surfaceContainerLow',
      0xfff9faf4,
      0xff1a1b16,
    ),
    surfaceContainer: surfaceContainer,
    surfaceContainerHigh: color(
      'surfaceContainerHigh',
      0xffeef1e5,
      0xff2b2c26,
    ),
    surfaceContainerHighest: color(
      'surfaceContainerHighest',
      0xffe0e5d2,
      0xff33342d,
    ),
    onSurface: color('onSurface', 0xff161811, 0xffecefdf),
    onSurfaceVariant: color('onSurfaceVariant', 0xff565a4b, 0xffc2c6b5),
    error: error,
    onError: color('onError', 0xffffffff, 0xff1c0b0b),
    errorContainer: color('errorContainer', 0xfffaebeb, 0xff442625),
    onErrorContainer: _color(appearance, 'onErrorContainer', error),
  );
  final theme = ThemeData(
    colorScheme: colors,
    scaffoldBackgroundColor: background,
    extensions: [cloverAppearance],
    fontFamily: uiFamily,
    cardTheme: const CardThemeData(
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.all(Radius.circular(CloverRadii.card)),
      ),
    ),
    dialogTheme: const DialogThemeData(
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.all(Radius.circular(CloverRadii.sheet)),
      ),
    ),
    bottomSheetTheme: const BottomSheetThemeData(
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.vertical(
          top: Radius.circular(CloverRadii.sheet),
        ),
      ),
    ),
    chipTheme: const ChipThemeData(
      shape: RoundedRectangleBorder(
        borderRadius: BorderRadius.all(Radius.circular(CloverRadii.chip)),
      ),
    ),
    inputDecorationTheme: const InputDecorationTheme(
      border: OutlineInputBorder(
        borderRadius: BorderRadius.all(Radius.circular(CloverRadii.nested)),
      ),
    ),
  );
  final typography = theme.textTheme;
  TextStyle scale(
    TextStyle? defaultStyle,
    double size,
    double line, [
    FontWeight weight = FontWeight.w400,
    double tracking = 0,
  ]) =>
      (defaultStyle ?? const TextStyle()).merge(
        _type(size, line, weight, tracking, uiFamily),
      );
  return theme.copyWith(
    textTheme: typography.copyWith(
      displayLarge: scale(
        typography.displayLarge,
        57,
        64,
        FontWeight.w400,
        -.25,
      ),
      displayMedium: scale(typography.displayMedium, 45, 52),
      displaySmall: scale(typography.displaySmall, 36, 44),
      headlineLarge: scale(typography.headlineLarge, 32, 40, FontWeight.w600),
      headlineMedium: scale(typography.headlineMedium, 28, 36, FontWeight.w600),
      headlineSmall: scale(
        typography.headlineSmall,
        28,
        isWenKai ? 36 : 34,
        FontWeight.w600,
        isWenKai ? 0 : -.2,
      ),
      titleLarge: scale(
        typography.titleLarge,
        18,
        isWenKai ? 25 : 24,
        FontWeight.w600,
        isWenKai ? .1 : 0,
      ),
      titleMedium: scale(
        typography.titleMedium,
        16,
        isWenKai ? 23 : 22,
        FontWeight.w600,
        isWenKai ? .1 : 0,
      ),
      titleSmall: scale(typography.titleSmall, 14, 18, FontWeight.w500),
      bodyLarge: scale(
        typography.bodyLarge,
        16,
        isWenKai ? 25 : 24,
        FontWeight.w400,
        isWenKai ? .15 : 0,
      ),
      bodyMedium: scale(
        typography.bodyMedium,
        14,
        isWenKai ? 21 : 20,
        FontWeight.w400,
        isWenKai ? .15 : 0,
      ),
      bodySmall: scale(typography.bodySmall, 12, 16),
      labelLarge: scale(typography.labelLarge, 14, 18, FontWeight.w500),
      labelMedium: scale(typography.labelMedium, 12, 16, FontWeight.w500),
      labelSmall: scale(typography.labelSmall, 11, 14, FontWeight.w500, .2),
    ),
  );
}

// Keep the platform's accessibility scaling curve and apply the app setting
// to the source size just as the Compose typography scales before resolving sp.
class CloverTextScaler extends TextScaler {
  CloverTextScaler(this.platform, this.scaleFactor);

  final TextScaler platform;
  final double scaleFactor;

  @override
  double scale(double fontSize) => platform.scale(fontSize * scaleFactor);

  @override
  double get textScaleFactor => scale(14) / 14;

  @override
  bool operator ==(Object other) =>
      other is CloverTextScaler &&
      other.platform == platform &&
      other.scaleFactor == scaleFactor;

  @override
  int get hashCode => Object.hash(platform, scaleFactor);
}
