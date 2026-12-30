import 'package:flutter_test/flutter_test.dart';
import '../lib/chat_message.dart' hide customerChatQuickReplies;
import '../lib/chat_quick_replies.dart';

void main() {
  test('Customer quick replies use only customer-authorized message IDs', () {
    expect(
      customerChatQuickReplies.keys.toSet(),
      {
        'customer_here',
        'customer_2min',
        'customer_at_gate',
        'customer_cant_see',
      },
    );
  });

  group('ChatMessage display text', () {
    final baseRow = <String, dynamic>{
      'id': 'message-1',
      'sender_id': 'hero-1',
      'created_at': '2026-12-30T00:00:00.000Z',
    };

    test('prefers English translation for incoming Hero free text', () {
      final message = ChatMessage.fromJson({
        ...baseRow,
        'original_text': 'ನಾನು ಬರುತ್ತಿದ್ದೇನೆ',
        'english_text': 'I am on my way',
        'quick_reply_id': null,
      });

      expect(message.text, 'I am on my way');
    });

    test('falls back to original text when English translation is absent', () {
      final message = ChatMessage.fromJson({
        ...baseRow,
        'original_text': 'Hello',
        'english_text': null,
        'quick_reply_id': null,
      });

      expect(message.text, 'Hello');
    });

    test('continues displaying a readable label for quick replies', () {
      final message = ChatMessage.fromJson({
        ...baseRow,
        'original_text': null,
        'english_text': null,
        'quick_reply_id': 'driver_arrived',
      });

      expect(message.text, "I've arrived.");
    });
  });
}
