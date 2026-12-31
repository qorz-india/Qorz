class ChatMessage {
  const ChatMessage({required this.id, required this.senderId, required this.createdAt, this.quickReplyId, this.originalText, this.englishText});
  final String id, senderId;
  final DateTime createdAt;
  final String? quickReplyId, originalText, englishText;
  factory ChatMessage.fromJson(Map<String, dynamic> row) => ChatMessage(
    id: row['id'] as String, senderId: row['sender_id'] as String,
    createdAt: DateTime.parse(row['created_at'] as String).toLocal(),
    quickReplyId: row['quick_reply_id'] as String?,
    originalText: row['original_text'] as String?,
    englishText: row['english_text'] as String?,
  );

  // Prefer the server-provided English translation for incoming Hero text.
  // Quick replies have no english_text, so they continue using the local label map.
  String get text => customerChatQuickReplies[quickReplyId] ?? englishText ?? originalText ?? (quickReplyId == null ? '' : 'Your Hero sent a quick message.');
}

const customerChatQuickReplies = <String,String>{
  'customer_here': "I'm here.", 'customer_2min': "I'll be there in 2 minutes.",
  'customer_at_gate': "I'm at the gate.", 'customer_cant_see': "I can't see you.",
  'driver_arrived': "I've arrived.", 'driver_traffic': "I'm delayed in traffic.",
  'driver_cant_find_location': "I can't find your location.", 'driver_at_gate': "I'm at the gate.",
};
