// ignore: deprecated_member_use
import 'package:flutter/material.dart';
import 'appearance.dart';

typedef PageAction = void Function(String name, [String value]);

class SectionCard extends StatelessWidget {
  const SectionCard({super.key, required this.children});
  final List<Widget> children;
  @override
  Widget build(BuildContext context) => Card(
        margin: const EdgeInsets.symmetric(vertical: 6),
        color: Theme.of(context).colorScheme.surface.withValues(
            alpha: CloverAppearance.of(context).wallpaper
                ? CloverAppearance.of(context).cardOpacity
                : 1),
        elevation: 0,
        shape: RoundedRectangleBorder(
            borderRadius: BorderRadius.circular(CloverRadii.card),
            side: BorderSide(
                color: Theme.of(context).colorScheme.outlineVariant,
                width: CloverRadii.hairline)),
        clipBehavior: Clip.antiAlias,
        child: Padding(
            padding: const EdgeInsets.all(14),
            child: Column(
                crossAxisAlignment: CrossAxisAlignment.stretch,
                children: children)),
      );
}

class SectionTitle extends StatelessWidget {
  const SectionTitle(this.text, {super.key});
  final String text;
  @override
  Widget build(BuildContext context) => Padding(
        padding: const EdgeInsets.only(top: 10, bottom: 6),
        child: Text(text,
            style: Theme.of(context)
                .textTheme
                .titleMedium
                ?.copyWith(fontWeight: FontWeight.w600)),
      );
}

class StateNotice extends StatelessWidget {
  const StateNotice(this.text, {super.key, this.error = false});
  final String text;
  final bool error;
  @override
  Widget build(BuildContext context) {
    final colors = Theme.of(context).colorScheme;
    return Padding(
        padding: const EdgeInsets.symmetric(vertical: 12),
        child: Text(text,
            style: TextStyle(
                color: error ? colors.error : colors.onSurfaceVariant)));
  }
}

class WorkspaceDetailPage extends StatelessWidget {
  const WorkspaceDetailPage({
    super.key,
    required this.detail,
    required this.onClose,
    required this.onOriginal,
    this.loading = false,
  });

  final Map detail;
  final VoidCallback onClose, onOriginal;
  final bool loading;

  @override
  Widget build(BuildContext context) => ListView(
        padding: const EdgeInsets.all(16),
        children: [
          if (loading) const LinearProgressIndicator(),
          SectionCard(
            children: [
              SectionTitle(detail['title'] as String),
              WorkspaceDetailFields(detail: detail, onOriginal: onOriginal),
              Align(
                alignment: Alignment.centerLeft,
                child: TextButton(onPressed: onClose, child: const Text('返回')),
              ),
            ],
          ),
        ],
      );
}

class WorkspaceDetailFields extends StatelessWidget {
  const WorkspaceDetailFields({
    super.key,
    required this.detail,
    required this.onOriginal,
  });

  final Map detail;
  final VoidCallback onOriginal;

  @override
  Widget build(BuildContext context) {
    final fields = (detail['fields'] as List? ?? const []).cast<Map>();
    return Column(
      crossAxisAlignment: CrossAxisAlignment.stretch,
      children: [
        for (final field in fields)
          Padding(
            padding: const EdgeInsets.only(bottom: 12),
            child: Column(
              crossAxisAlignment: CrossAxisAlignment.start,
              children: [
                Text(field['label'],
                    style: Theme.of(context).textTheme.labelMedium),
                SelectableText(field['value']),
              ],
            ),
          ),
        if (detail['protected'] == true)
          Align(
            alignment: Alignment.centerLeft,
            child: TextButton(
              onPressed: onOriginal,
              child: const Text('在安全窗口查看原文'),
            ),
          )
        else if (fields.isEmpty)
          const StateNotice('暂无详情'),
      ],
    );
  }
}

class StatusPill extends StatelessWidget {
  const StatusPill(this.label, {super.key});
  final String label;
  @override
  Widget build(BuildContext context) => Container(
        decoration: BoxDecoration(
            color: Theme.of(context).colorScheme.primaryContainer,
            borderRadius: BorderRadius.circular(CloverRadii.chip)),
        padding: const EdgeInsets.symmetric(horizontal: 9, vertical: 4),
        child: Text(label,
            style: cloverNumeric(Theme.of(context)
                .textTheme
                .labelMedium
                ?.copyWith(
                    color: Theme.of(context).colorScheme.onPrimaryContainer))),
      );
}

class FilterBar extends StatelessWidget {
  const FilterBar(
      {super.key,
      required this.options,
      required this.selected,
      required this.onChanged});
  final Map<String, String> options;
  final String selected;
  final ValueChanged<String> onChanged;
  @override
  Widget build(BuildContext context) => SingleChildScrollView(
        scrollDirection: Axis.horizontal,
        child: Row(children: [
          for (final item in options.entries)
            Padding(
                padding: const EdgeInsets.only(right: 8),
                child: ChoiceChip(
                    label: Text(item.value),
                    selected: selected == item.key,
                    showCheckmark: false,
                    onSelected: (_) => onChanged(item.key)))
        ]),
      );
}

class SearchField extends StatefulWidget {
  const SearchField(
      {super.key,
      required this.value,
      required this.hint,
      required this.onChanged,
      this.onSubmitted});
  final String value, hint;
  final ValueChanged<String> onChanged;
  final ValueChanged<String>? onSubmitted;
  @override
  State<SearchField> createState() => _SearchFieldState();
}

class _SearchFieldState extends State<SearchField> {
  late final controller = TextEditingController(text: widget.value);
  final focus = FocusNode();
  @override
  void didUpdateWidget(SearchField oldWidget) {
    super.didUpdateWidget(oldWidget);
    // A polling response must never interrupt the IME's composing range.
    if (!focus.hasFocus &&
        oldWidget.value != widget.value &&
        controller.text != widget.value) {
      controller.text = widget.value;
    }
  }

  @override
  void dispose() {
    controller.dispose();
    focus.dispose();
    super.dispose();
  }

  @override
  Widget build(BuildContext context) => TextField(
        controller: controller,
        focusNode: focus,
        onChanged: widget.onChanged,
        onSubmitted: widget.onSubmitted,
        textInputAction: TextInputAction.search,
        decoration: InputDecoration(
          hintText: widget.hint,
          prefixIcon: const Icon(Icons.search),
          filled: true,
          fillColor: Theme.of(context).colorScheme.surface,
          isDense: true,
          border: OutlineInputBorder(
              borderRadius: BorderRadius.circular(CloverRadii.nested)),
          suffixIcon: ValueListenableBuilder(
              valueListenable: controller,
              builder: (context, value, _) => value.text.isEmpty
                  ? const SizedBox.shrink()
                  : IconButton(
                      tooltip: '清空',
                      icon: const Icon(Icons.close),
                      onPressed: () {
                        controller.clear();
                        widget.onChanged('');
                      })),
        ),
      );
}
