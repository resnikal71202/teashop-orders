// Reads the Java fixtures with package:teashop_orders and writes them back.
//
//   dart run bin/xlang.dart <fixtures-dir> <out-dir>
import 'dart:io';
import 'dart:typed_data';

import 'package:teashop_orders/v1.dart' as v1;
import 'package:teashop_orders/v2.dart' as v2;

final placedAt = DateTime.utc(2026, 1, 15, 9, 30, 0, 123);
final occurredAt = DateTime.utc(2026, 1, 15, 9, 30, 1);

void check(bool ok, String what) {
  if (!ok) throw StateError('xlang check failed: $what');
}

Uint8List Function(String) reader(String dir) =>
    (name) => File('$dir/$name.bin').readAsBytesSync();

void write(String dir, Map<String, Uint8List> values) {
  Directory(dir).createSync(recursive: true);
  values.forEach(
    (name, bytes) => File('$dir/$name.bin').writeAsBytesSync(bytes),
  );
}

void checkV1Order(v1.Order order) {
  check(order.orderId == 'ord-fixture-1', 'orderId ${order.orderId}');
  check(
    order.status == v1.OrderStatus.orderStatusPlaced,
    'status ${order.status}',
  );
  check(order.lines.isNotEmpty, 'no lines');
  final sum = order.lines.fold<int>(
    0,
    (acc, l) => acc + l.quantity * l.unitPriceCents.toInt(),
  );
  check(order.totalCents.toInt() == sum, 'total ${order.totalCents} != $sum');
  check(order.placedAt.toDateTime() == placedAt, 'placedAt ${order.placedAt}');
}

void runV1(String src, String dst) {
  final read = reader(src);
  final event = v1.OrderEvent.fromBytes(read('OrderEvent'));
  check(event.eventId == 'evt-fixture-1', 'eventId ${event.eventId}');
  check(
    event.occurredAt.toDateTime() == occurredAt,
    'occurredAt ${event.occurredAt}',
  );
  checkV1Order(event.order!);

  final order = v1.Order.fromBytes(read('Order'));
  checkV1Order(order);
  final line = v1.OrderLine.fromBytes(read('OrderLine'));
  check(line.sku == order.lines.first.sku, 'line ${line.sku}');

  final f = v1.V1ForyModule.getFory();
  // Not event.toBytes(): foryc 1.7.8's Dart toBytes() calls serialize(this)
  // without reference tracking, while the Java and Python code of the same schema
  // track references. Java's reader then fails on the root ("Index -1 out of
  // bounds" in MapRefReader). Python accepts both. Upstream issue, see README.
  write(dst, {
    'OrderEvent': f.serialize(event, trackRef: true),
    'Order': f.serialize(order, trackRef: true),
    'OrderLine': f.serialize(line, trackRef: true),
  });
  print('dart v1: ${order.lines.length} lines, total ${order.totalCents}');
}

void checkV2Order(v2.Order order) {
  check(order.orderId == 'ord-fixture-1', 'orderId ${order.orderId}');
  check(
    order.status == v2.OrderStatus.orderStatusPaid,
    'status ${order.status}',
  );
  check(order.lines.isNotEmpty, 'no lines');
  check(order.total!.currency == 'EUR', 'currency ${order.total!.currency}');
  final sum = order.lines.fold<int>(0, (acc, l) {
    check(
      l.unitPrice!.currency == 'EUR',
      'line currency ${l.unitPrice!.currency}',
    );
    return acc + l.quantity * l.unitPrice!.amountMinor.toInt();
  });
  check(
    order.total!.amountMinor.toInt() == sum,
    'total ${order.total!.amountMinor} != $sum',
  );
  check(order.placedAt.toDateTime() == placedAt, 'placedAt ${order.placedAt}');
}

void runV2(String src, String dst) {
  final read = reader(src);
  final event = v2.OrderEvent.fromBytes(read('OrderEvent'));
  check(event.eventId == 'evt-fixture-2', 'eventId ${event.eventId}');
  check(
    event.occurredAt.toDateTime() == occurredAt,
    'occurredAt ${event.occurredAt}',
  );
  check(
    event.previousStatus == v2.OrderStatus.orderStatusPlaced,
    'previousStatus ${event.previousStatus}',
  );
  checkV2Order(event.order!);

  final order = v2.Order.fromBytes(read('Order'));
  checkV2Order(order);
  final line = v2.OrderLine.fromBytes(read('OrderLine'));
  check(line.sku == order.lines.first.sku, 'line ${line.sku}');
  final money = v2.Money.fromBytes(read('Money'));
  check(money == order.total, 'money $money');

  final f = v2.V2ForyModule.getFory(); // trackRef: see runV1
  write(dst, {
    'OrderEvent': f.serialize(event, trackRef: true),
    'Order': f.serialize(order, trackRef: true),
    'OrderLine': f.serialize(line, trackRef: true),
    'Money': f.serialize(money, trackRef: true),
  });
  print(
    'dart v2: ${order.lines.length} lines, total ${money.amountMinor} ${money.currency}',
  );
}

void main(List<String> args) {
  runV1('${args[0]}/v1', '${args[1]}/v1');
  runV2('${args[0]}/v2', '${args[1]}/v2');
  print('dart: wrote ${args[1]}');
}
