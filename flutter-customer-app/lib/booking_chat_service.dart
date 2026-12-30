import 'dart:async';
import 'dart:convert';
import 'dart:io';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;
import 'chat_message.dart';

class BookingChatService {
  static const _url = 'https://wuoxlqhjguyvbehfhlot.supabase.co';
  static const _key = 'sb_publishable_Is-BYJsAwfGxafN_tt4vLQ_MjNRX7d-';
  static const _storage = FlutterSecureStorage();
  final _client = http.Client();
  WebSocket? _socket;
  StreamSubscription<dynamic>? _subscription;
  Timer? _heartbeat;
  String? userId;
  Future<Map<String,String>> _headers() async {
    final token = await _storage.read(key: 'customer_access_token');
    userId = await _storage.read(key: 'customer_user_id');
    if (token == null || userId == null) throw Exception('Please sign in again.');
    return {'apikey':_key,'Authorization':'Bearer $token','Content-Type':'application/json'};
  }
  Future<List<ChatMessage>> load(String bookingId) async {
    final headers = await _headers();
    final uri = Uri.parse('$_url/rest/v1/chat_messages').replace(queryParameters:{'booking_id':'eq.$bookingId','select':'id,sender_id,quick_reply_id,original_text,original_language,english_text,created_at','order':'created_at.asc,id.asc'});
    final r = await _client.get(uri,headers:headers).timeout(const Duration(seconds:20));
    if(r.statusCode != 200) throw Exception('Unable to load chat. Please try again.');
    return (jsonDecode(r.body) as List).map((e)=>ChatMessage.fromJson(Map<String,dynamic>.from(e as Map))).toList();
  }
  Future<void> send(String bookingId,{String? text,String? quickId}) async {
    final headers=await _headers();
    final response=await _client.post(
      Uri.parse('$_url/rest/v1/chat_messages'),
      headers:{...headers,'Prefer':'return=representation'},
      body:jsonEncode({'booking_id':bookingId,'sender_id':userId,'sender_type':'customer','message_type':quickId==null?'text':'quick_reply',if(quickId!=null)'quick_reply_id':quickId,if(text!=null)'original_text':text,if(text!=null)'original_language':'en',if(text!=null)'english_text':text}),
    ).timeout(const Duration(seconds:20));
    if(response.statusCode<200||response.statusCode>=300) throw Exception('Message not sent. Please try again.');

    // Persisted chat messages must still succeed if push delivery is temporarily unavailable.
    try {
      final rows=jsonDecode(response.body);
      final messageId=rows is List && rows.isNotEmpty ? rows.first['id']?.toString() : null;
      final token=headers['Authorization']?.replaceFirst('Bearer ','');
      if(messageId!=null && token!=null && token.isNotEmpty) {
        await _client.post(
          Uri.parse('$_url/functions/v1/notify-partner-chat'),
          headers:{'apikey':_key,'Authorization':'Bearer $token','Content-Type':'application/json'},
          body:jsonEncode({'message_id':messageId}),
        ).timeout(const Duration(seconds:8));
      }
    } catch (_) {
      // Do not report a persisted chat message as failed solely because FCM is unavailable.
    }
  }
  Future<void> watch(String bookingId,void Function() onChange) async {
    final h=await _headers();
    final token=h['Authorization']!.substring(7);
    final socket=await WebSocket.connect('wss://wuoxlqhjguyvbehfhlot.supabase.co/realtime/v1/websocket?apikey=$_key&vsn=1.0.0').timeout(const Duration(seconds:8));
    _socket=socket;
    final topic='realtime:customer-chat:$bookingId';
    _subscription=socket.listen((raw){try {final m=jsonDecode(raw.toString()) as Map<String,dynamic>; if(m['event']=='postgres_changes') onChange();} catch (_) {}},onError:(_){},onDone:(){});
    socket.add(jsonEncode({'topic':topic,'event':'phx_join','payload':{'config':{'broadcast':{'ack':false,'self':false},'presence':{'key':''},'postgres_changes':[{'event':'INSERT','schema':'public','table':'chat_messages','filter':'booking_id=eq.$bookingId'}]},'access_token':token},'ref':'1','join_ref':'1'}));
    var ref=1;
    _heartbeat=Timer.periodic(const Duration(seconds:25),(_){try{socket.add(jsonEncode({'topic':'phoenix','event':'heartbeat','payload':{},'ref':(++ref).toString()}));}catch(_){ }});
  }
  void dispose(){_heartbeat?.cancel();_subscription?.cancel();_socket?.close();_client.close();}
}
