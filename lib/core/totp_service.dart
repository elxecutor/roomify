import 'package:otp/otp.dart';

class TotpService {
  final String secretBase32;

  const TotpService(this.secretBase32);

  int currentTotpHash({DateTime? at}) {
    final code = OTP.generateTOTPCodeString(
      secretBase32,
      (at ?? DateTime.now()).millisecondsSinceEpoch,
      interval: 30,
      algorithm: Algorithm.SHA1,
      isGoogle: true,
    );
    return int.parse(code);
  }

  bool isValid(int receivedHash, {DateTime? at}) {
    final now = at ?? DateTime.now();
    final candidates = [
      currentTotpHash(at: now.subtract(const Duration(seconds: 30))),
      currentTotpHash(at: now),
      currentTotpHash(at: now.add(const Duration(seconds: 30))),
    ];
    return candidates.contains(receivedHash);
  }
}
