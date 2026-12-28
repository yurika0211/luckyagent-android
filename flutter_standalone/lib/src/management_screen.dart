// ignore: deprecated_member_use
import 'package:flutter/material.dart';

import 'client.dart';
import 'gateway.dart';

abstract class ManagementScreen extends StatefulWidget {
  const ManagementScreen({super.key, required this.workspace});
  final Workspace workspace;
}

/// A route belongs to one uninterrupted activation of one workspace. In
/// particular, switching A -> B -> A must never revive the old route.
abstract class ManagementState<T extends ManagementScreen> extends State<T> {
  late final Workspace owner = widget.workspace;
  ManagementCall? _call;
  bool _expired = false;
  bool _reading = false;

  bool get current =>
      mounted &&
      !_expired &&
      owner.active &&
      identical(widget.workspace, owner);
  bool get busy => _call != null;
  bool owns(ManagementCall call) => current && identical(call, _call);

  @override
  void initState() {
    super.initState();
    _expired = !owner.active;
    owner.addListener(_checkOwner);
  }

  @override
  void didUpdateWidget(T oldWidget) {
    super.didUpdateWidget(oldWidget);
    if (!identical(widget.workspace, owner)) _expire();
  }

  void _checkOwner() {
    if (!_expired && !owner.active) setState(_expire);
  }

  void _expire() {
    _expired = true;
    _closeCall();
    clearData();
  }

  void _closeCall() {
    _call?.close();
    _call = null;
    _reading = false;
  }

  ManagementCall begin({required bool reading}) {
    _closeCall();
    _reading = reading;
    return _call = owner.gateway.startManagement();
  }

  void finish(ManagementCall call) {
    if (owns(call)) setState(_closeCall);
  }

  void clearData();
  void onReadCancelled();
  Widget buildPage(BuildContext context);

  Widget? get cancelButton {
    final call = _call;
    if (call == null || !_reading) return null;
    return IconButton(
      tooltip: '取消读取',
      icon: const Icon(Icons.close),
      onPressed: () {
        if (!owns(call)) return;
        setState(() {
          _closeCall();
          onReadCancelled();
        });
      },
    );
  }

  Widget _expiredPage() => Scaffold(
        appBar: AppBar(),
        body: const Center(child: Text('电脑已切换，请返回会话列表')),
      );

  Widget scopedDetail(Widget child) => ListenableBuilder(
        listenable: owner,
        child: child,
        builder: (_, detail) => current ? detail! : _expiredPage(),
      );

  @override
  void dispose() {
    owner.removeListener(_checkOwner);
    _closeCall();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => PopScope<void>(
        // A page remains mounted during the reverse animation. Invalidate
        // before a pending verification can start its write during that gap.
        onPopInvokedWithResult: (didPop, _) {
          if (didPop) _expire();
        },
        child: current ? buildPage(context) : _expiredPage(),
      );
}
