import 'dart:async';
import 'package:flutter/material.dart';
import 'booking_chat_service.dart';
import 'chat_message.dart' hide customerChatQuickReplies;
import 'chat_quick_replies.dart';

class BookingChatSheet extends StatefulWidget {
  const BookingChatSheet({super.key,required this.bookingId});
  final String bookingId;
  @override State<BookingChatSheet> createState()=>_BookingChatSheetState();
}
class _BookingChatSheetState extends State<BookingChatSheet>{
  final _service=BookingChatService();
  final _text=TextEditingController();
  List<ChatMessage> _messages=[];
  Timer? _poll;
  bool _loading=true,_sending=false;
  String? _error;
  @override void initState(){super.initState();_refresh();_service.watch(widget.bookingId,_refresh).catchError((_){});_poll=Timer.periodic(const Duration(seconds:5),(_)=>_refresh());}
  Future<void> _refresh() async {try{final rows=await _service.load(widget.bookingId);if(mounted)setState((){_messages=rows;_loading=false;_error=null;});}catch(_){if(mounted)setState((){_loading=false;_error='Unable to load chat. Please try again.';});}}
  Future<void> _send({String? quickId}) async {final value=_text.text.trim();if(_sending||(quickId==null&&(value.isEmpty||value.length>2000)))return;setState(()=>_sending=true);try{await _service.send(widget.bookingId,quickId:quickId,text:quickId==null?value:null);if(quickId==null&&_text.text.trim()==value)_text.clear();await _refresh();}catch(_){if(mounted)ScaffoldMessenger.of(context).showSnackBar(const SnackBar(content:Text('Message not sent. Please try again.')));}finally{if(mounted)setState(()=>_sending=false);}}
  @override void dispose(){_poll?.cancel();_service.dispose();_text.dispose();super.dispose();}
  @override Widget build(BuildContext context)=>SafeArea(child:Padding(padding:EdgeInsets.only(bottom:MediaQuery.of(context).viewInsets.bottom),child:SizedBox(height:MediaQuery.of(context).size.height*.72,child:Column(children:[
    Row(children:[const Expanded(child:Padding(padding:EdgeInsets.all(16),child:Text('CHAT HERO',style:TextStyle(fontWeight:FontWeight.bold)))),IconButton(onPressed:()=>Navigator.of(context).pop(),icon:const Icon(Icons.close))]),
    Expanded(child:_loading?const Center(child:CircularProgressIndicator()):_error!=null&&_messages.isEmpty?Center(child:TextButton(onPressed:_refresh,child:Text(_error!))):ListView.builder(itemCount:_messages.length,itemBuilder:(context,i){final m=_messages[i];final mine=m.senderId==_service.userId;return Align(alignment:mine?Alignment.centerRight:Alignment.centerLeft,child:Container(margin:const EdgeInsets.symmetric(horizontal:12,vertical:4),padding:const EdgeInsets.all(12),decoration:BoxDecoration(color:mine?Colors.orange.shade100:Colors.grey.shade200,borderRadius:BorderRadius.circular(12)),child:Text(m.text)));})),
    Wrap(spacing:6,children:customerChatQuickReplies.entries.map((e)=>ActionChip(label:Text(e.value),onPressed:_sending?null:()=>_send(quickId:e.key))).toList()),
    Padding(padding:const EdgeInsets.all(12),child:Row(children:[Expanded(child:TextField(controller:_text,maxLength:2000,decoration:const InputDecoration(hintText:'Type in English',counterText:''))),IconButton(onPressed:_sending?null:()=>_send(),icon:const Icon(Icons.send))])),
  ]))));
}
