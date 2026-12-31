import 'dart:async';
import 'dart:convert';
import 'package:http/http.dart' as http;
import 'package:flutter/material.dart';
import 'booking_chat_service.dart';
import 'customer_push_service.dart';
import 'chat_unread_service.dart';
import 'design_system.dart';
import 'chat_message.dart' hide customerChatQuickReplies;
import 'chat_quick_replies.dart';

class BookingChatSheet extends StatefulWidget {
  const BookingChatSheet({super.key,required this.bookingId});
  final String bookingId;
  @override State<BookingChatSheet> createState()=>_BookingChatSheetState();
}
class _BookingChatSheetState extends State<BookingChatSheet>{
  final _service=BookingChatService();
  static const _pushUrl='https://wuoxlqhjguyvbehfhlot.supabase.co';
  static const _pushKey='sb_publishable_Is-BYJsAwfGxafN_tt4vLQ_MjNRX7d-';
  final _pushClient=http.Client();
  final _readState=ChatUnreadService();
  final _text=TextEditingController();
  final _scrollController=ScrollController();
  List<ChatMessage> _messages=[];
  Timer? _poll;
  bool _loading=true,_sending=false,_refreshing=false,_refreshQueued=false;
  String? _error;
  @override void initState(){super.initState();_refresh();_service.watch(widget.bookingId,_refresh).catchError((_){});_poll=Timer.periodic(const Duration(seconds:5),(_){if(mounted&&!_sending)_refresh();});}
  Future<void> _refresh() async {
    if (!mounted) return;
    if (_refreshing) { _refreshQueued = true; return; }
    _refreshing = true;
    try {
      final rows = await _service.load(widget.bookingId);
      final shouldRevealLatest = _messages.isEmpty || (rows.isNotEmpty && _messages.last.id != rows.last.id);
      if (mounted) setState(() { _messages = rows; _loading = false; _error = null; });
      if (shouldRevealLatest) {
        WidgetsBinding.instance.addPostFrameCallback((_) {
          if (mounted && _scrollController.hasClients) {
            _scrollController.animateTo(_scrollController.position.maxScrollExtent,
              duration: const Duration(milliseconds: 220), curve: Curves.easeOut);
          }
        });
      }
      final lastMessageAt = rows.isEmpty ? DateTime.now() : rows.map((message) => message.createdAt).reduce((a, b) => a.isAfter(b) ? a : b);
      try { await _readState.markRead(widget.bookingId, through: lastMessageAt); } catch (_) { /* Keep chat readable if local read-state storage is unavailable. */ }
    } catch (_) {
      if (mounted) setState(() { _loading = false; _error = 'Unable to load chat. Please try again.'; });
    } finally {
      _refreshing = false;
      if (mounted && _refreshQueued) {
        _refreshQueued = false;
        unawaited(_refresh());
      }
    }
  }
  Future<void> _send({String? quickId}) async {
    final value=_text.text.trim();
    if(_sending||(quickId==null&&(value.isEmpty||value.length>2000)))return;
    setState(()=>_sending=true);
    try {
      await _service.send(widget.bookingId,quickId:quickId,text:quickId==null?value:null);
      if(quickId==null&&_text.text.trim()==value)_text.clear();
      await _refresh();
      // Trigger push only after the chat row is persisted; push failure never rolls back chat.
      try {
        final rows=await _service.load(widget.bookingId);
        final own=rows.where((m)=>m.senderId==_service.userId).toList();
        if(own.isNotEmpty) {
          own.sort((a,b){final byTime=b.createdAt.compareTo(a.createdAt);return byTime!=0?byTime:b.id.compareTo(a.id);});
          final token=await CustomerPushService.instance.validAccessToken();
          if(token!=null&&token.isNotEmpty) {
            await _pushClient.post(
              Uri.parse('$_pushUrl/functions/v1/notify-partner-chat'),
              headers:{'apikey':_pushKey,'Authorization':'Bearer $token','Content-Type':'application/json'},
              body:jsonEncode({'message_id':own.first.id}),
            ).timeout(const Duration(seconds:8));
          }
        }
      } catch (_) { /* Chat remains delivered in-app if push is unavailable. */ }
    } catch (_) {
      if(mounted)ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content:Text('Message not sent. Please try again.')));
    } finally {if(mounted)setState(()=>_sending=false);}
  }
  @override void dispose(){_poll?.cancel();_service.dispose();_readState.dispose();_text.dispose();_scrollController.dispose();_pushClient.close();super.dispose();}
  @override Widget build(BuildContext context)=>SafeArea(child:Container(decoration:const BoxDecoration(color:QorzDesign.canvas,borderRadius:BorderRadius.vertical(top:Radius.circular(24))),child:Padding(padding:EdgeInsets.only(bottom:MediaQuery.of(context).viewInsets.bottom),child:SizedBox(height:MediaQuery.of(context).size.height*.76,child:Column(children:[
    Padding(padding:const EdgeInsets.fromLTRB(18,16,12,12),child:Row(children:[
      const Icon(Icons.support_agent_rounded,color:Color(0xFFE76523),size:27),
      const SizedBox(width:10),
      const Expanded(child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
        Text('CHAT WITH YOUR HERO',style:TextStyle(fontWeight:FontWeight.w900,fontSize:15,letterSpacing:.35,color:Color(0xFF292522))),
        SizedBox(height:3),Text('Messages between you and your assigned Hero',style:TextStyle(fontSize:11,color:Color(0xFF786F66))),
      ])),
      IconButton(onPressed:()=>Navigator.of(context).pop(),icon:const Icon(Icons.close))
    ])),
    const Divider(height:1,color:QorzDesign.border),
    Expanded(child:_loading
      ? const Center(child: QorzFeedbackPanel(
          title: 'Loading your chat',
          message: 'Please wait while messages are retrieved.',
          loading: true,
        ))
      : _error!=null&&_messages.isEmpty
        ? Center(child: Padding(
            padding: const EdgeInsets.all(18),
            child: QorzFeedbackPanel(
              title: 'Chat could not be loaded',
              message: _error!,
              icon: Icons.cloud_off_rounded,
              isError: true,
              actionLabel: 'RETRY',
              onAction: _refresh,
            ),
          ))
        : _messages.isEmpty
          ? const Center(child: Padding(
              padding: EdgeInsets.all(18),
              child: QorzFeedbackPanel(
                title: 'No messages yet',
                message: 'Send a message to your Hero when you need help.',
                icon: Icons.forum_outlined,
              ),
            ))
          : ListView.builder(controller:_scrollController,padding:const EdgeInsets.symmetric(vertical:10),itemCount:_messages.length,itemBuilder:(context,i){
      final m=_messages[i];final mine=m.senderId==_service.userId;
      return Align(alignment:mine?Alignment.centerRight:Alignment.centerLeft,child:Container(
        constraints:BoxConstraints(maxWidth:MediaQuery.of(context).size.width*.78),
        margin:const EdgeInsets.symmetric(horizontal:14,vertical:5),padding:const EdgeInsets.fromLTRB(13,9,13,8),
        decoration:BoxDecoration(color:mine?const Color(0xFFFFF0E4):Colors.white,border:Border.all(color:mine?const Color(0xFFFFD6B5):QorzDesign.border),borderRadius:BorderRadius.only(topLeft:const Radius.circular(16),topRight:const Radius.circular(16),bottomLeft:Radius.circular(mine?16:4),bottomRight:Radius.circular(mine?4:16))),
        child:Column(crossAxisAlignment:CrossAxisAlignment.start,children:[
          Text(mine?'You':'Your Hero',style:TextStyle(fontSize:10,fontWeight:FontWeight.w900,color:mine?const Color(0xFFB94D17):const Color(0xFF596273))),
          const SizedBox(height:4),Text(m.text,style:const TextStyle(fontSize:14,color:QorzDesign.ink,height:1.4)),
          const SizedBox(height:4),Align(alignment:Alignment.centerRight,child:Text(TimeOfDay.fromDateTime(m.createdAt).format(context),style:const TextStyle(fontSize:9,color:Color(0xFF8A8179))))
        ])
      ));
    })),
    if(_sending) const Padding(
      padding: EdgeInsets.symmetric(horizontal: 16, vertical: 5),
      child: Row(
        mainAxisAlignment: MainAxisAlignment.center,
        children: [
          SizedBox(width: 14, height: 14, child: CircularProgressIndicator(strokeWidth: 2)),
          SizedBox(width: 8),
          Text('Sending message…', style: TextStyle(fontSize: 11, color: QorzDesign.muted)),
        ],
      ),
    ),
    Padding(padding:const EdgeInsets.symmetric(horizontal:12,vertical:6),child:Align(alignment:Alignment.centerLeft,child:Text('QUICK MESSAGES',style:TextStyle(fontSize:10,fontWeight:FontWeight.w900,letterSpacing:.5,color:Color(0xFF786F66))))),
    Wrap(spacing:6,runSpacing:2,alignment:WrapAlignment.center,children:customerChatQuickReplies.entries.map((e)=>ActionChip(label:Text(e.value,style:const TextStyle(fontSize:11)),onPressed:_sending?null:()=>_send(quickId:e.key))).toList()),
    Padding(padding:const EdgeInsets.fromLTRB(12,8,12,12),child:Row(children:[Expanded(child:TextField(controller:_text,maxLength:2000,decoration:InputDecoration(hintText:'Message your Hero…',counterText:'',filled:true,fillColor:const Color(0xFFF7F7F7),border:OutlineInputBorder(borderRadius:BorderRadius.circular(18),borderSide:BorderSide.none),contentPadding:const EdgeInsets.symmetric(horizontal:14,vertical:12)))),const SizedBox(width:8),IconButton.filled(onPressed:_sending?null:()=>_send(),style:IconButton.styleFrom(backgroundColor:const Color(0xFFE76523),foregroundColor:Colors.white),icon:const Icon(Icons.send_rounded))]))
  ])))));
}
