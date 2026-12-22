import 'package:flutter_onnxruntime/flutter_onnxruntime.dart';

class ModelLoader{
  static const String _modelAsset = 'assets/models/wildlife_v3.onnx';
  final OnnxRuntime _runtime = OnnxRuntime();

  Future<OrtSession> load() async{
    final options = OrtSessionOptions(
      providers: [OrtProvider.CPU]
    );
    final session = await _runtime.createSessionFromAsset(
      _modelAsset,
      options: options
    );
    return session;
  }

}