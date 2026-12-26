import 'dart:convert';

import 'package:flutter/services.dart';

import 'auth_api.dart';

abstract interface class AuthSessionStore {
  Future<AuthSession?> read();
  Future<void> write(AuthSession? session);
}

class AndroidAuthSessionStore implements AuthSessionStore {
  AndroidAuthSessionStore(this.server);

  static const _channel = MethodChannel('vn_wildlife/auth_session');
  final String server;

  @override
  Future<AuthSession?> read() async {
    final stored = await _channel.invokeMethod<String>('read');
    if (stored == null) return null;
    final data = jsonDecode(stored) as Map<String, dynamic>;
    if (data['server'] != server) return null;
    return AuthSession.fromStoredJson(data);
  }

  @override
  Future<void> write(AuthSession? session) async {
    if (session == null ||
        session.refreshToken == null ||
        session.userId == null) {
      await _channel.invokeMethod<void>('clear');
      return;
    }
    await _channel.invokeMethod<void>(
      'write',
      jsonEncode({'server': server, ...session.toStoredJson()}),
    );
  }
}
