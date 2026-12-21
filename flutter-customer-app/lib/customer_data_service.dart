import 'dart:convert';
import 'package:flutter_secure_storage/flutter_secure_storage.dart';
import 'package:http/http.dart' as http;
class CustomerBooking {
  const CustomerBooking({
    required this.id,
    required this.code,
    required this.pickup,
    required this.dropoff,
    required this.status,
    required this.createdAt,
    required this.scheduledAt,
    required this.estimatedFare,
    required this.paymentAmount,
    required this.paymentStatus,
    required this.paymentMethod,
    required this.details,
  });

  final String id, code, pickup, dropoff, status;
  final DateTime? createdAt, scheduledAt;
  final double estimatedFare, paymentAmount;
  final String? paymentStatus, paymentMethod;
  final Map<String, dynamic> details;

  factory CustomerBooking.fromJson(Map<String, dynamic> j) {
    DateTime? date(dynamic value) => value == null ? null : DateTime.tryParse(value.toString())?.toLocal();
    double number(dynamic value) => value is num ? value.toDouble() : double.tryParse(value?.toString() ?? '') ?? 0;
    return CustomerBooking(
      id: j['id']?.toString() ?? '',
      code: j['booking_code']?.toString() ?? '',
      pickup: j['pickup']?.toString() ?? '',
      dropoff: j['dropoff']?.toString() ?? '',
      status: j['status']?.toString() ?? 'requested',
      createdAt: date(j['created_at']),
      scheduledAt: date(j['scheduled_at']),
      estimatedFare: number(j['estimated_fare']),
      paymentAmount: number(j['payment_amount']),
      paymentStatus: j['payment_status']?.toString(),
      paymentMethod: j['payment_method']?.toString(),
      details: j['booking_details'] is Map
          ? Map<String, dynamic>.from(j['booking_details'] as Map)
          : <String, dynamic>{},
    );
  }

  bool get isCancelled => status.toLowerCase() == 'cancelled';
  bool get isCompleted => status.toLowerCase() == 'completed';
}
class CustomerProfile {
  const CustomerProfile({required this.id, required this.name, required this.gender, required this.phone, required this.phoneVerified, required this.email});
  final String id, name, gender, phone;
  final bool phoneVerified;
  final String? email;
  factory CustomerProfile.fromJson(Map<String,dynamic> j) => CustomerProfile(
    id: j['id']?.toString() ?? '',
    name: j['full_name']?.toString() ?? '',
    gender: j['gender']?.toString() ?? '',
    phone: j['phone']?.toString() ?? '',
    phoneVerified: j['phone_verified'] == true,
    email: j['email']?.toString(),
  );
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
  Future<CustomerProfile> loadProfile() async {
    final uid=await _storage.read(key:'customer_user_id');
    if(uid==null||uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final uri=Uri.parse('$_url/rest/v1/customers').replace(queryParameters:{
      'select':'id,full_name,gender,phone,phone_verified,email',
      'id':'eq.$uid',
      'limit':'1',
    });
    final r=await http.get(uri,headers:await _headers()).timeout(const Duration(seconds:20));
    if(r.statusCode<200||r.statusCode>=300) throw Exception(_error(r));
    final rows=jsonDecode(r.body) as List<dynamic>;
    if(rows.isEmpty) throw Exception('Customer profile was not found.');
    return CustomerProfile.fromJson(Map<String,dynamic>.from(rows.first as Map));
  }
  Future<void> requestPhoneChange(String phoneDigits) async {
    if(!RegExp(r'^[6-9][0-9]{9}{required String name, required String gender, required String? email}) async {
    final uid=await _storage.read(key:'customer_user_id');
    if(uid==null||uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final uri=Uri.parse('$_url/rest/v1/customers').replace(queryParameters:{'id':'eq.$uid','select':'id,full_name,gender,phone,phone_verified,email'});
    final r=await http.patch(uri,headers:{...await _headers(),'Prefer':'return=representation'},body:jsonEncode({
      'full_name':name.trim(),'gender':gender,'email':(email==null||email.trim().isEmpty)?null:email.trim(),
    })).timeout(const Duration(seconds:20));
    if(r.statusCode<200||r.statusCode>=300) throw Exception(_error(r));
    final rows=jsonDecode(r.body) as List<dynamic>;
    if(rows.isEmpty) throw Exception('Profile was not updated. Check customer permissions.');
    return CustomerProfile.fromJson(Map<String,dynamic>.from(rows.first as Map));
  }
  Future<CustomerBooking> createBooking({required String userId,required String serviceType,required String pickup,required String dropoff}) async {
    final r=await http.post(Uri.parse('$_url/rest/v1/bookings?select=id,booking_code,pickup,dropoff,status,created_at,scheduled_at,estimated_fare,payment_amount,payment_status,payment_method,booking_details'),headers:{...await _headers(),'Prefer':'return=representation'},body:jsonEncode({'user_id':userId,'service_type':serviceType,'pickup':pickup.trim(),'dropoff':dropoff.trim(),'estimated_fare':0,'status':'requested','booking_details':{'source':'qorz_flutter_customer'}})).timeout(const Duration(seconds:25));
    if(r.statusCode<200||r.statusCode>=300) throw Exception(_error(r));
    final rows=jsonDecode(r.body) as List<dynamic>; if(rows.isEmpty) throw Exception('Server did not return the new booking.');
    return CustomerBooking.fromJson(Map<String,dynamic>.from(rows.first as Map));
  }
  Future<List<CustomerBooking>> loadMyBookings() async {
    final uid=await _storage.read(key:'customer_user_id'); if(uid==null||uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final uri=Uri.parse('$_url/rest/v1/bookings').replace(queryParameters:{'select':'id,booking_code,pickup,dropoff,status,created_at,scheduled_at,estimated_fare,payment_amount,payment_status,payment_method,booking_details','user_id':'eq.$uid','order':'created_at.desc','limit':'50'});
    final r=await http.get(uri,headers:await _headers()).timeout(const Duration(seconds:20));
    if(r.statusCode<200||r.statusCode>=300) throw Exception(_error(r));
    return (jsonDecode(r.body) as List<dynamic>).map((e)=>CustomerBooking.fromJson(Map<String,dynamic>.from(e as Map))).toList();
  }
  String _error(http.Response r){try{final d=jsonDecode(r.body);if(d is Map)return (d['message']??d['details']??d['hint']??d['error']??'Request failed (${r.statusCode})').toString();}catch(_){}return 'Request failed (${r.statusCode}). Please try again.';}
}).hasMatch(phoneDigits)) throw Exception('Enter a valid 10-digit Indian mobile number.');
    final headers=await _headers();
    final r=await http.patch(Uri.parse('$_url/auth/v1/user'),headers:{...headers,'apikey':_key},body:jsonEncode({'phone':'+91$phoneDigits'})).timeout(const Duration(seconds:25));
    if(r.statusCode<200||r.statusCode>=300) throw Exception(_error(r));
  }
  Future<CustomerProfile> verifyPhoneChange({required String phoneDigits,required String otp}) async {
    if(!RegExp(r'^[6-9][0-9]{9}{required String name, required String gender, required String? email}) async {
    final uid=await _storage.read(key:'customer_user_id');
    if(uid==null||uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final uri=Uri.parse('$_url/rest/v1/customers').replace(queryParameters:{'id':'eq.$uid','select':'id,full_name,gender,phone,phone_verified,email'});
    final r=await http.patch(uri,headers:{...await _headers(),'Prefer':'return=representation'},body:jsonEncode({
      'full_name':name.trim(),'gender':gender,'email':(email==null||email.trim().isEmpty)?null:email.trim(),
    })).timeout(const Duration(seconds:20));
    if(r.statusCode<200||r.statusCode>=300) throw Exception(_error(r));
    final rows=jsonDecode(r.body) as List<dynamic>;
    if(rows.isEmpty) throw Exception('Profile was not updated. Check customer permissions.');
    return CustomerProfile.fromJson(Map<String,dynamic>.from(rows.first as Map));
  }
  Future<CustomerBooking> createBooking({required String userId,required String serviceType,required String pickup,required String dropoff}) async {
    final r=await http.post(Uri.parse('$_url/rest/v1/bookings?select=id,booking_code,pickup,dropoff,status,created_at,scheduled_at,estimated_fare,payment_amount,payment_status,payment_method,booking_details'),headers:{...await _headers(),'Prefer':'return=representation'},body:jsonEncode({'user_id':userId,'service_type':serviceType,'pickup':pickup.trim(),'dropoff':dropoff.trim(),'estimated_fare':0,'status':'requested','booking_details':{'source':'qorz_flutter_customer'}})).timeout(const Duration(seconds:25));
    if(r.statusCode<200||r.statusCode>=300) throw Exception(_error(r));
    final rows=jsonDecode(r.body) as List<dynamic>; if(rows.isEmpty) throw Exception('Server did not return the new booking.');
    return CustomerBooking.fromJson(Map<String,dynamic>.from(rows.first as Map));
  }
  Future<List<CustomerBooking>> loadMyBookings() async {
    final uid=await _storage.read(key:'customer_user_id'); if(uid==null||uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final uri=Uri.parse('$_url/rest/v1/bookings').replace(queryParameters:{'select':'id,booking_code,pickup,dropoff,status,created_at,scheduled_at,estimated_fare,payment_amount,payment_status,payment_method,booking_details','user_id':'eq.$uid','order':'created_at.desc','limit':'50'});
    final r=await http.get(uri,headers:await _headers()).timeout(const Duration(seconds:20));
    if(r.statusCode<200||r.statusCode>=300) throw Exception(_error(r));
    return (jsonDecode(r.body) as List<dynamic>).map((e)=>CustomerBooking.fromJson(Map<String,dynamic>.from(e as Map))).toList();
  }
  String _error(http.Response r){try{final d=jsonDecode(r.body);if(d is Map)return (d['message']??d['details']??d['hint']??d['error']??'Request failed (${r.statusCode})').toString();}catch(_){}return 'Request failed (${r.statusCode}). Please try again.';}
}).hasMatch(phoneDigits)||!RegExp(r'^\\d{6}{required String name, required String gender, required String? email}) async {
    final uid=await _storage.read(key:'customer_user_id');
    if(uid==null||uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final uri=Uri.parse('$_url/rest/v1/customers').replace(queryParameters:{'id':'eq.$uid','select':'id,full_name,gender,phone,phone_verified,email'});
    final r=await http.patch(uri,headers:{...await _headers(),'Prefer':'return=representation'},body:jsonEncode({
      'full_name':name.trim(),'gender':gender,'email':(email==null||email.trim().isEmpty)?null:email.trim(),
    })).timeout(const Duration(seconds:20));
    if(r.statusCode<200||r.statusCode>=300) throw Exception(_error(r));
    final rows=jsonDecode(r.body) as List<dynamic>;
    if(rows.isEmpty) throw Exception('Profile was not updated. Check customer permissions.');
    return CustomerProfile.fromJson(Map<String,dynamic>.from(rows.first as Map));
  }
  Future<CustomerBooking> createBooking({required String userId,required String serviceType,required String pickup,required String dropoff}) async {
    final r=await http.post(Uri.parse('$_url/rest/v1/bookings?select=id,booking_code,pickup,dropoff,status,created_at,scheduled_at,estimated_fare,payment_amount,payment_status,payment_method,booking_details'),headers:{...await _headers(),'Prefer':'return=representation'},body:jsonEncode({'user_id':userId,'service_type':serviceType,'pickup':pickup.trim(),'dropoff':dropoff.trim(),'estimated_fare':0,'status':'requested','booking_details':{'source':'qorz_flutter_customer'}})).timeout(const Duration(seconds:25));
    if(r.statusCode<200||r.statusCode>=300) throw Exception(_error(r));
    final rows=jsonDecode(r.body) as List<dynamic>; if(rows.isEmpty) throw Exception('Server did not return the new booking.');
    return CustomerBooking.fromJson(Map<String,dynamic>.from(rows.first as Map));
  }
  Future<List<CustomerBooking>> loadMyBookings() async {
    final uid=await _storage.read(key:'customer_user_id'); if(uid==null||uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final uri=Uri.parse('$_url/rest/v1/bookings').replace(queryParameters:{'select':'id,booking_code,pickup,dropoff,status,created_at,scheduled_at,estimated_fare,payment_amount,payment_status,payment_method,booking_details','user_id':'eq.$uid','order':'created_at.desc','limit':'50'});
    final r=await http.get(uri,headers:await _headers()).timeout(const Duration(seconds:20));
    if(r.statusCode<200||r.statusCode>=300) throw Exception(_error(r));
    return (jsonDecode(r.body) as List<dynamic>).map((e)=>CustomerBooking.fromJson(Map<String,dynamic>.from(e as Map))).toList();
  }
  String _error(http.Response r){try{final d=jsonDecode(r.body);if(d is Map)return (d['message']??d['details']??d['hint']??d['error']??'Request failed (${r.statusCode})').toString();}catch(_){}return 'Request failed (${r.statusCode}). Please try again.';}
}).hasMatch(otp)) throw Exception('Enter a valid mobile number and 6-digit OTP.');
    final headers=await _headers();
    final verify=await http.post(Uri.parse('$_url/auth/v1/verify'),headers:{...headers,'apikey':_key},body:jsonEncode({'type':'phone_change','phone':'+91$phoneDigits','token':otp})).timeout(const Duration(seconds:25));
    if(verify.statusCode<200||verify.statusCode>=300) throw Exception(_error(verify));
    final authResult=jsonDecode(verify.body) as Map<String,dynamic>;
    if(authResult['access_token'] is String) await _storage.write(key:'customer_access_token',value:authResult['access_token'] as String);
    if(authResult['refresh_token'] is String) await _storage.write(key:'customer_refresh_token',value:authResult['refresh_token'] as String);
    final uid=await _storage.read(key:'customer_user_id');
    final patch=await http.patch(Uri.parse('$_url/rest/v1/customers').replace(queryParameters:{'id':'eq.$uid','select':'id,full_name,gender,phone,phone_verified,email'}),headers:{...headers,'Prefer':'return=representation'},body:jsonEncode({'phone':'+91$phoneDigits','phone_verified':true})).timeout(const Duration(seconds:20));
    if(patch.statusCode<200||patch.statusCode>=300) throw Exception(_error(patch));
    final rows=jsonDecode(patch.body) as List<dynamic>;
    if(rows.isEmpty) throw Exception('Phone verified, but profile sync failed. Please refresh your profile.');
    return CustomerProfile.fromJson(Map<String,dynamic>.from(rows.first as Map));
  }
  Future<CustomerProfile> updateProfile({required String name, required String gender, required String? email}) async {
    final uid=await _storage.read(key:'customer_user_id');
    if(uid==null||uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final uri=Uri.parse('$_url/rest/v1/customers').replace(queryParameters:{'id':'eq.$uid','select':'id,full_name,gender,phone,phone_verified,email'});
    final r=await http.patch(uri,headers:{...await _headers(),'Prefer':'return=representation'},body:jsonEncode({
      'full_name':name.trim(),'gender':gender,'email':(email==null||email.trim().isEmpty)?null:email.trim(),
    })).timeout(const Duration(seconds:20));
    if(r.statusCode<200||r.statusCode>=300) throw Exception(_error(r));
    final rows=jsonDecode(r.body) as List<dynamic>;
    if(rows.isEmpty) throw Exception('Profile was not updated. Check customer permissions.');
    return CustomerProfile.fromJson(Map<String,dynamic>.from(rows.first as Map));
  }
  Future<CustomerBooking> createBooking({required String userId,required String serviceType,required String pickup,required String dropoff}) async {
    final r=await http.post(Uri.parse('$_url/rest/v1/bookings?select=id,booking_code,pickup,dropoff,status,created_at,scheduled_at,estimated_fare,payment_amount,payment_status,payment_method,booking_details'),headers:{...await _headers(),'Prefer':'return=representation'},body:jsonEncode({'user_id':userId,'service_type':serviceType,'pickup':pickup.trim(),'dropoff':dropoff.trim(),'estimated_fare':0,'status':'requested','booking_details':{'source':'qorz_flutter_customer'}})).timeout(const Duration(seconds:25));
    if(r.statusCode<200||r.statusCode>=300) throw Exception(_error(r));
    final rows=jsonDecode(r.body) as List<dynamic>; if(rows.isEmpty) throw Exception('Server did not return the new booking.');
    return CustomerBooking.fromJson(Map<String,dynamic>.from(rows.first as Map));
  }
  Future<List<CustomerBooking>> loadMyBookings() async {
    final uid=await _storage.read(key:'customer_user_id'); if(uid==null||uid.isEmpty) throw Exception('Customer account ID is missing. Please log in again.');
    final uri=Uri.parse('$_url/rest/v1/bookings').replace(queryParameters:{'select':'id,booking_code,pickup,dropoff,status,created_at,scheduled_at,estimated_fare,payment_amount,payment_status,payment_method,booking_details','user_id':'eq.$uid','order':'created_at.desc','limit':'50'});
    final r=await http.get(uri,headers:await _headers()).timeout(const Duration(seconds:20));
    if(r.statusCode<200||r.statusCode>=300) throw Exception(_error(r));
    return (jsonDecode(r.body) as List<dynamic>).map((e)=>CustomerBooking.fromJson(Map<String,dynamic>.from(e as Map))).toList();
  }
  String _error(http.Response r){try{final d=jsonDecode(r.body);if(d is Map)return (d['message']??d['details']??d['hint']??d['error']??'Request failed (${r.statusCode})').toString();}catch(_){}return 'Request failed (${r.statusCode}). Please try again.';}
}