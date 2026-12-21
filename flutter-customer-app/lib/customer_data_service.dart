import 'dart:convert';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;
class CustomerBooking {
  const CustomerBooking({required this.id,required this.code,required this.pickup,required this.dropoff,required this.status});
  final String id,code,pickup,dropoff,status;
  factory CustomerBooking.fromJson(Map<String,dynamic> j)=>CustomerBooking(id:j['id']?.toString()??'',code:j['booking_code']?.toString()??'',pickup:j['pickup']?.toString()??'',dropoff:j['dropoff']?.toString()??'',status:j['status']?.toString()??'requested');
}
class CustomerDataService {
  static const _url='https://wuoxlqhjguyvbehfhlot.supabase.co';
  static const _key='sb_publishable_Is-BYJsAwfGxafN_tt4vLQ_MjNRX7d-';
  static const _storage=FlutterSecureStorage();
  Future<Map<String,String>> _headers() async {
    final token=await _storage.read(key:'customer_access_token');
    if(token==null||token.isEmpty) throw Exception('Login session expired. Please log in again.');
    return {'apikey':_key,'Authorization':'Bearer $token','Content-Type':'application/json','Accept':'application/json'};
  }
  Future<CustomerBooking> createBooking({required String userId,required String serviceType,required String pickup,required String dropoff}) async {
    final r=await http.post(Uri.parse('$_url/rest/v1/bookings?select=id,booking_code,pickup,dropoff,status'),headers:{...await _headers(),'Prefer':'return=representation'},body:jsonEncode({'user_id':userId,'service_type':serviceType,'pickup':pickup.trim(),'dropoff':dropoff.trim(),'estimated_fare':0,'status':'requested','booking_details':{'source':'qorz_flutter_customer'}})).timeout(const Duration(seconds:25));
    if(r.statusCode<200||r.statusCode>=300) throw Exception(_error(r));
    final rows=jsonDecode(r.body) as List<dynamic>; if(rows.isEmpty) throw Exception('Server did not return the new booking.');
    return CustomerBooking.fromJson(Map<String,dynamic>.from(rows.first as Map));
  }
  Future<List<CustomerBooking>> loadMyBookings() async {
    final uid=await _storage.read(key:'customer_user_id'); if(uid==null||uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final uri=Uri.parse('$_url/rest/v1/bookings').replace(queryParameters:{'select':'id,booking_code,pickup,dropoff,status,created_at','user_id':'eq.$uid','order':'created_at.desc','limit':'50'});
    final r=await http.get(uri,headers:await _headers()).timeout(const Duration(seconds:20));
    if(r.statusCode<200||r.statusCode>=300) throw Exception(_error(r));
    return (jsonDecode(r.body) as List<dynamic>).map((e)=>CustomerBooking.fromJson(Map<String,dynamic>.from(e as Map))).toList();
  }
  String _error(http.Response r){try{final d=jsonDecode(r.body);if(d is Map)return (d['message']??d['details']??d['hint']??d['error']??'Request failed (${r.statusCode})').toString();}catch(_){}return 'Request failed (${r.statusCode}). Please try again.';}
}