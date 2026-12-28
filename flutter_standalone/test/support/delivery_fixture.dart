import 'package:luckyagent_standalone/src/models.dart';

const deliveryId = '0123456789abcdef';
const artifact =
    '/api/v1/artifacts?path=workspace%2Fdeliverables%2F$deliveryId.mp4';
const initial = <String, Object?>{
  'deliverable_id': deliveryId,
  'mime_type': 'video/mp4',
  'preview_kind': 'video',
  'file_size': 8,
};

const videoFile = <String, Object?>{
  'file_id': deliveryId,
  'file_name': 'fixture.mp4',
  'file_url': artifact,
  'file_size': 8,
  'mime_type': 'video/mp4',
};

List<Message> deliveryTranscript({
  Json state = initial,
  Json file = videoFile,
  String tool = 'file_send',
  bool interrupted = false,
  bool success = true,
  bool enabled = true,
}) =>
    [
      Message.fromJson({'role': 'user', 'content': '生成文件'}, 0),
      Message.fromJson({
        'role': 'assistant',
        'tool_calls': [
          {
            'function': {
              'name': 'present_ui',
              'arguments': {
                'tree_id': 'file-send-$deliveryId',
                'state': 'complete',
                'nodes': [
                  {
                    'id': 'file-send-card',
                    'type': 'WebWidget',
                    'props': {
                      'html': '<p>fixture</p>',
                      'allow_actions': enabled,
                      'initial_state': state,
                    },
                  }
                ],
              }
            }
          }
        ],
      }, 1),
      Message.fromJson({
        'role': 'tool',
        'name': tool,
        'success': success,
        'attachments': [file],
      }, 2),
      Message.fromJson({
        'role': 'assistant',
        'content': '完成',
        'interrupted': interrupted,
      }, 3),
    ];
