// Keep the embedded module SDK-only.
// ignore: deprecated_member_use
import 'package:flutter/material.dart';

class CloverAppearance extends ThemeExtension<CloverAppearance> {
  const CloverAppearance({
    this.wallpaper = false,
    this.chromeOpacity = .62,
    this.cardOpacity = .82,
    this.drawerOpacity = .90,
  });

  factory CloverAppearance.fromSnapshot(Map snapshot) {
    double opacity(String name, int fallback) =>
        ((snapshot[name] as num? ?? fallback).clamp(0, 100) / 100).toDouble();
    return CloverAppearance(
      wallpaper: snapshot['wallpaper'] == true,
      chromeOpacity: opacity('chromeOpacity', 62),
      cardOpacity: opacity('cardOpacity', 82),
      drawerOpacity: opacity('drawerOpacity', 90),
    );
  }

  final bool wallpaper;
  final double chromeOpacity;
  final double cardOpacity;
  final double drawerOpacity;

  @override
  bool operator ==(Object other) =>
      other is CloverAppearance &&
      other.wallpaper == wallpaper &&
      other.chromeOpacity == chromeOpacity &&
      other.cardOpacity == cardOpacity &&
      other.drawerOpacity == drawerOpacity;

  @override
  int get hashCode =>
      Object.hash(wallpaper, chromeOpacity, cardOpacity, drawerOpacity);

  static CloverAppearance of(BuildContext context) =>
      Theme.of(context).extension<CloverAppearance>() ??
      const CloverAppearance();

  @override
  CloverAppearance copyWith({
    bool? wallpaper,
    double? chromeOpacity,
    double? cardOpacity,
    double? drawerOpacity,
  }) =>
      CloverAppearance(
        wallpaper: wallpaper ?? this.wallpaper,
        chromeOpacity: chromeOpacity ?? this.chromeOpacity,
        cardOpacity: cardOpacity ?? this.cardOpacity,
        drawerOpacity: drawerOpacity ?? this.drawerOpacity,
      );

  @override
  CloverAppearance lerp(CloverAppearance? other, double t) {
    if (other == null) return this;
    double blend(double a, double b) => a + (b - a) * t;
    return CloverAppearance(
      wallpaper: t < .5 ? wallpaper : other.wallpaper,
      chromeOpacity: blend(chromeOpacity, other.chromeOpacity),
      cardOpacity: blend(cardOpacity, other.cardOpacity),
      drawerOpacity: blend(drawerOpacity, other.drawerOpacity),
    );
  }
}

ThemeData cloverTheme(Map appearance) {
  Color color(String key, int fallback) =>
      Color(appearance[key] as int? ?? fallback);
  final dark = appearance['dark'] == true;
  final primary = color('primary', 0xff3f8a37);
  final background = color('background', 0xfff9faf4);
  final colors = ColorScheme.fromSeed(
    seedColor: primary,
    brightness: dark ? Brightness.dark : Brightness.light,
  ).copyWith(
    primary: primary,
    onPrimary: color('onPrimary', 0xffffffff),
    primaryContainer: color('primaryContainer', 0xffe9efd9),
    onPrimaryContainer: color('onPrimaryContainer', 0xff16190f),
    secondary: primary,
    secondaryContainer: color('primaryContainer', 0xffe9efd9),
    outline: color('outline', 0xffe0e5d2),
    outlineVariant: color('outline', 0xffe0e5d2),
    surface: color('surface', 0xffffffff),
    surfaceContainer: color('surfaceVariant', 0xfff0f3e7),
    onSurface: color('onSurface', 0xff161811),
    onSurfaceVariant: color('onSurfaceVariant', 0xff565a4b),
    error: color('error', 0xffbf4d4d),
  );
  final theme = ThemeData(
    colorScheme: colors,
    scaffoldBackgroundColor: background,
    extensions: [CloverAppearance.fromSnapshot(appearance)],
    fontFamily: appearance['fontFamily'] == 'serif' ? 'serif' : null,
  );
  final typography = theme.textTheme;
  TextStyle? size(
    TextStyle? style,
    double point,
    double line, [
    FontWeight weight = FontWeight.w400,
  ]) =>
      style?.copyWith(
        fontSize: point,
        height: line / point,
        fontWeight: weight,
      );
  return theme.copyWith(
    textTheme: typography.copyWith(
      headlineSmall: size(typography.headlineSmall, 28, 34, FontWeight.w600),
      titleLarge: size(typography.titleLarge, 18, 24, FontWeight.w600),
      titleMedium: size(typography.titleMedium, 16, 22, FontWeight.w600),
      titleSmall: size(typography.titleSmall, 14, 18, FontWeight.w500),
      bodyLarge: size(typography.bodyLarge, 16, 24),
      bodyMedium: size(typography.bodyMedium, 14, 20),
      bodySmall: size(typography.bodySmall, 12, 16),
      labelLarge: size(typography.labelLarge, 14, 18, FontWeight.w500),
      labelMedium: size(typography.labelMedium, 12, 16, FontWeight.w500),
      labelSmall: size(typography.labelSmall, 11, 14, FontWeight.w500),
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
