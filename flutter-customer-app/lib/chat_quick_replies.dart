const customerChatQuickReplies = <String, String>{
  'customer_here': "I'm here.",
  'customer_2min': "I'll be there in 2 minutes.",
  'customer_at_gate': "I'm at the gate.",
  'customer_cant_see': "I can't see you.",
};
bool isCustomerChatActive(String status) => const {'accepted','assigned','driver_assigned','driver_arrived','arrived','trip_started','in_progress'}.contains(status.toLowerCase());
