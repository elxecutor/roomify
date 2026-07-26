// ignore_for_file: constant_identifier_names

const String ATTENDANCE_SERVICE_UUID = "0000ff00-0000-1000-8000-00805f9b34fb";
const String RANK_SERVICE_UUID = "0000ff01-0000-1000-8000-00805f9b34fb";
const String RECEIPT_SERVICE_UUID = "0000ff02-0000-1000-8000-00805f9b34fb";

const int PROFESSOR_RANK = 0;
const int PANIC_HOP_SCORE = 255;

const Duration RANK_REBROADCAST_INTERVAL = Duration(seconds: 2);
const Duration STALENESS_TIMEOUT = Duration(seconds: 8);
const Duration SUBMIT_REBROADCAST_INTERVAL = Duration(milliseconds: 250);

const int BACKOFF_MIN_MS = 10;
const int BACKOFF_MAX_MS = 150;
