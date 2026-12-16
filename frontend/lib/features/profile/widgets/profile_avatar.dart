import 'package:material_ui/material_ui.dart';

class ProfileAvatar extends StatelessWidget {
  const ProfileAvatar({
    super.key,
    required this.image,
    required this.radius,
    this.backgroundColor,
    this.foregroundColor,
    this.iconSize,
  });

  final ImageProvider<Object>? image;
  final double radius;
  final Color? backgroundColor;
  final Color? foregroundColor;
  final double? iconSize;

  @override
  Widget build(BuildContext context) {
    final photo = image;
    final placeholder = Icon(
      Icons.person_outline,
      size: iconSize ?? radius * 1.2,
    );
    return CircleAvatar(
      radius: radius,
      backgroundColor: backgroundColor,
      foregroundColor: foregroundColor,
      child: photo == null
          ? placeholder
          : ClipOval(
              child: Image(
                image: photo,
                width: radius * 2,
                height: radius * 2,
                fit: BoxFit.cover,
                errorBuilder: (_, _, _) => Center(child: placeholder),
              ),
            ),
    );
  }
}
