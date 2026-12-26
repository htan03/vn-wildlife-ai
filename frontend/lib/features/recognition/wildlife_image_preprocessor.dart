import 'dart:math' as math;
import 'dart:typed_data';

import 'package:image/image.dart' as img;

import 'prepared_image.dart';

class ImagePreprocessor {
  static const int inputSize = 640;
  static const int _maxLongSide = 2048;
  static const int _maxJpegBytes = 5 * 1024 * 1024;

  PreparedImage prepare(Uint8List imageBytes) {
    final decode = img.decodeImage(imageBytes);
    if (decode == null) throw const FormatException('Không thể giải mã');
    // Ép về 8bit, các dòng điện thoại khác có thể chụp ra ảnh 10/12/16bit
    var oriented = img
        .bakeOrientation(decode)
        .convert(format: img.Format.uint8, numChannels: 3);
    final longSide = math.max(oriented.width, oriented.height);
    if (longSide > _maxLongSide) {
      final scale = _maxLongSide / longSide;
      oriented = img.copyResize(
        oriented,
        width: math.max(1, (oriented.width * scale).round()),
        height: math.max(1, (oriented.height * scale).round()),
        interpolation: img.Interpolation.linear,
      );
    }

    // Chép pixel sang ảnh mới để bỏ EXIF, bao gồm tọa độ có sẵn trong tệp gốc.
    final clean = img.Image(
      width: oriented.width,
      height: oriented.height,
      numChannels: 3,
    );
    img.compositeImage(clean, oriented);
    var jpeg = img.encodeJpg(clean, quality: 90);
    for (
      var quality = 80;
      jpeg.lengthInBytes > _maxJpegBytes && quality >= 30;
      quality -= 10
    ) {
      jpeg = img.encodeJpg(clean, quality: quality);
    }
    if (jpeg.lengthInBytes > _maxJpegBytes) {
      throw const FormatException('Không thể nén ảnh xuống tối đa 5 MB.');
    }
    final image = img.decodeJpg(jpeg);
    if (image == null) {
      throw const FormatException('Không thể đọc ảnh JPEG đã chuẩn hóa.');
    }

    // Giữ tỷ lệ và thêm viền để được ảnh 640 × 640
    final result = _letterbox(image);
    // Chuyển ảnh thành dữ liệu số thực theo thứ tự CHW
    final inputData = _toCHWFloat32(result.image);
    return PreparedImage(
      inputData: inputData,
      displayBytes: jpeg,
      letterbox: result.info,
    );
  }

  int _roundPython(double value) {
    final intPart = value.floor();
    final decimalPart = value - intPart;

    if (decimalPart < 0.5) return intPart;

    if (decimalPart > 0.5) return intPart + 1;

    return intPart.isEven
        ? intPart
        : intPart + 1; // .isEven: kiểm tra có phải số chẵn
  }

  // Tính kích thước theo kiểu letterbox
  ({img.Image image, LetterboxInfo info}) _letterbox(img.Image image) {
    final scale = math.min(inputSize / image.width, inputSize / image.height);
    // Trường hợp * scale < 0.5 -> lấy 1
    final resizedWidth = math.max(1, _roundPython(image.width * scale));
    final resizedHeight = math.max(1, _roundPython(image.height * scale));
    // Resize ảnh, giữ kích thước đã tính theo cùng một tỷ lệ.
    final resized = img.copyResize(
      image,
      width: resizedWidth,
      height: resizedHeight,
      // nội suy tuyến tính
      interpolation: img.Interpolation.linear,
    );
    // Tạo nền RGB vuông để ảnh đầu vào luôn có kích thước cố định
    final padded = img.Image(
      width: inputSize,
      height: inputSize,
      numChannels: 3,
    );
    // Màu viền xám thường dùng trong letterbox của YOLO
    img.fill(padded, color: img.ColorRgb8(114, 114, 114));
    // Tìm điểm đặt ảnh lên trên ảnh nền
    // ~/ chia lấy phần nguyên
    final padLeft = (inputSize - resizedWidth) ~/ 2;
    final padTop = (inputSize - resizedHeight) ~/ 2;

    final letterboxed = img.compositeImage(
      padded,
      resized,
      dstX: padLeft,
      dstY: padTop,
    );

    final info = LetterboxInfo(
      originalWidth: image.width,
      originalHeight: image.height,
      resizedWidth: resizedWidth,
      resizedHeight: resizedHeight,
      padLeft: padLeft,
      padTop: padTop,
    );

    return (image: letterboxed, info: info);
  }

  // Chuyển ảnh thành CHW float32
  Float32List _toCHWFloat32(img.Image image) {
    final planeSize = inputSize * inputSize;

    // Cấp phát ba vùng liên tiếp để lưu kênh R, G, B
    final data = Float32List(3 * planeSize);

    for (var y = 0; y < inputSize; y++) {
      for (var x = 0; x < inputSize; x++) {
        final pixel = image.getPixel(x, y);

        // chuyển từ tọa độ 2 chiều sang mảng 1 chiều
        // (0;0) -> 0
        // (1;0) -> 1
        // (639;0) -> 639
        // (0;1) -> 640
        final index = y * inputSize + x;

        // Sắp xếp theo CHW, chuẩn hóa màu về khoảng 0–1.
        // CHW(3,640,640): ghi hết giá trị mặt phẳng 640x640 của kênh R -> G -> B
        // [R0, R1, R2,.. G0, G1, G2,... B0, B1, B2,...]
        data[index] = pixel.r / 255.0;
        data[planeSize + index] = pixel.g / 255.0;
        data[2 * planeSize + index] = pixel.b / 255.0;
      }
    }

    return data;
  }
}
