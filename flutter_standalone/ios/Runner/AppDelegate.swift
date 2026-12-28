import Flutter
import ImageIO
import UIKit
import Vision

@main
@objc class AppDelegate: FlutterAppDelegate, FlutterImplicitEngineDelegate {
  private var pairing: FlutterMethodChannel?
  private var links: FlutterMethodChannel?
  override func application(
    _ application: UIApplication,
    didFinishLaunchingWithOptions launchOptions: [UIApplication.LaunchOptionsKey: Any]?
  ) -> Bool {
    return super.application(application, didFinishLaunchingWithOptions: launchOptions)
  }

  func didInitializeImplicitFlutterEngine(_ engineBridge: FlutterImplicitEngineBridge) {
    GeneratedPluginRegistrant.register(with: engineBridge.pluginRegistry)
    if let browser = engineBridge.pluginRegistry.registrar(forPlugin: "LuckyAgentLinks") {
      let channel = FlutterMethodChannel(
        name: "luckyagent.standalone/links", binaryMessenger: browser.messenger())
      links = channel
      channel.setMethodCallHandler { call, result in
        guard call.method == "openBrowser" else {
          result(FlutterMethodNotImplemented)
          return
        }
        guard let raw = call.arguments as? String,
          let page = URLComponents(string: raw),
          page.scheme == "https", page.host?.isEmpty == false,
          page.user == nil, page.password == nil, (page.port ?? 443) == 443,
          let url = page.url
        else {
          result(false)
          return
        }
        UIApplication.shared.open(url, options: [:]) { result($0) }
      }
    }
    guard let registrar = engineBridge.pluginRegistry.registrar(forPlugin: "LuckyAgentPairingImage")
    else { return }
    let channel = FlutterMethodChannel(
      name: "luckyagent.standalone/pairing", binaryMessenger: registrar.messenger())
    pairing = channel
    channel.setMethodCallHandler { call, result in
      guard call.method == "decodeImage" else {
        result(FlutterMethodNotImplemented)
        return
      }
      guard let input = call.arguments as? FlutterStandardTypedData,
        input.data.count <= 16 * 1024 * 1024
      else {
        result(nil)
        return
      }
      DispatchQueue.global(qos: .userInitiated).async {
        let decoded = AppDelegate.readPairingImage(input.data)
        DispatchQueue.main.async { result(decoded) }
      }
    }
  }

  private static func readPairingImage(_ data: Data) -> String? {
    guard let source = CGImageSourceCreateWithData(data as CFData, nil),
      let image = CGImageSourceCreateThumbnailAtIndex(source, 0, [
        kCGImageSourceCreateThumbnailFromImageAlways: true,
        kCGImageSourceCreateThumbnailWithTransform: true,
        kCGImageSourceThumbnailMaxPixelSize: 1600,
      ] as CFDictionary)
    else { return nil }
    let request = VNDetectBarcodesRequest()
    request.symbologies = [.qr]
    do {
      try VNImageRequestHandler(cgImage: image, options: [:]).perform([request])
      return request.results?.first?.payloadStringValue
    } catch {
      return nil
    }
  }
}
