// Reads the Java fixtures with package:teashop_orders and writes them back.
//
//   dart run bin/xlang.dart <fixtures-dir> <out-dir>
import 'dart:io';
import 'dart:typed_data';

import 'package:teashop_orders/v1.dart';

void check(bool ok, String what) {
  if (!ok) throw StateError('xlang check failed: $what');
}

void checkOrder(Order order) {
  check(order.orderId == 'ord-fixture-1', 'orderId ${order.orderId}');
  check(
    order.status == OrderStatus.orderStatusPlaced,
    'status ${order.status}',
  );
  check(order.lines.isNotEmpty, 'no lines');
  final sum = order.lines.fold<int>(
    0,
    (acc, l) => acc + l.quantity * l.unitPriceCents.toInt(),
  );
  check(order.totalCents.toInt() == sum, 'total ${order.totalCents} != $sum');
  check(
    order.placedAt.toDateTime() == DateTime.utc(2026, 1, 15, 9, 30, 0, 123),
    'placedAt ${order.placedAt}',
  );
}

void main(List<String> args) {
  final src = Directory('${args[0]}/v1');
  final dst = Directory('${args[1]}/v1')..createSync(recursive: true);
  Uint8List read(String name) =>
      File('${src.path}/$name.bin').readAsBytesSync();

  final event = OrderEvent.fromBytes(read('OrderEvent'));
  check(event.eventId == 'evt-fixture-1', 'eventId ${event.eventId}');
  check(
    event.occurredAt.toDateTime() == DateTime.utc(2026, 1, 15, 9, 30, 1),
    'occurredAt ${event.occurredAt}',
  );
  checkOrder(event.order!);

  final order = Order.fromBytes(read('Order'));
  checkOrder(order);
  final line = OrderLine.fromBytes(read('OrderLine'));
  check(line.sku == order.lines.first.sku, 'line ${line.sku}');

  final f = V1ForyModule.getFory();
  // Not event.toBytes(): foryc 1.7.8's Dart toBytes() calls serialize(this)
  // without reference tracking, while the Java and Python code of the same schema
  // track references. Java's reader then fails on the root ("Index -1 out of
  // bounds" in MapRefReader). Python accepts both. Upstream issue, see README.
  final values = {
    'OrderEvent': f.serialize(event, trackRef: true),
    'Order': f.serialize(order, trackRef: true),
    'OrderLine': f.serialize(line, trackRef: true),
  };
  values.forEach(
    (name, bytes) => File('${dst.path}/$name.bin').writeAsBytesSync(bytes),
  );
  print(
    'dart: ${order.lines.length} lines, total ${order.totalCents}; wrote ${dst.path}',
  );
}
