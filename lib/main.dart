import 'package:flutter/widgets.dart';
import 'package:flutter/services.dart';
import 'package:flutter/gestures.dart';
import 'package:flutter/foundation.dart';

void main() {
  WidgetsFlutterBinding.ensureInitialized();
  SystemNavigator.setFrameworkHandlesBack(true);
  SystemChrome.setSystemUIOverlayStyle(SystemUiOverlayStyle.light);
  runApp(const Akkar());
}

class Akkar extends StatefulWidget {
  const Akkar({super.key});
  @override
  State<Akkar> createState() => _AkkarState();
}

class _AkkarState extends State<Akkar> with WidgetsBindingObserver {
  static const channel = MethodChannel('akkar/android');
  bool ready = false;
  bool failed = false;
  int generation = 0;

  @override
  void initState() {
    super.initState();
    WidgetsBinding.instance.addObserver(this);
    channel.setMethodCallHandler((call) async {
      if (mounted && (call.method == 'loaded' || call.method == 'failed')) {
        setState(() {
          ready = true;
          failed = call.method == 'failed';
        });
      }
    });
  }

  @override
  void dispose() {
    channel.setMethodCallHandler(null);
    WidgetsBinding.instance.removeObserver(this);
    super.dispose();
  }

  @override
  Future<bool> didPopRoute() async {
    if (ready && !failed && await channel.invokeMethod<bool>('back') == true) {
      return true;
    }
    await channel.invokeMethod<void>('minimize');
    return true;
  }

  @override
  Widget build(BuildContext context) => MediaQuery.fromView(
    view: View.of(context),
    child: Directionality(
      textDirection: TextDirection.ltr,
      child: ColoredBox(
        color: const Color(0xff060d20),
        child: SafeArea(child: Builder(builder: (context) => Padding(
          padding: EdgeInsets.only(bottom: MediaQuery.viewInsetsOf(context).bottom),
          child: Stack(fit: StackFit.expand, children: [
            AndroidView(
              key: ValueKey(generation),
              viewType: 'akkar/reader',
              layoutDirection: TextDirection.ltr,
              gestureRecognizers: {Factory<OneSequenceGestureRecognizer>(() => EagerGestureRecognizer())},
            ),
            if (!ready || failed) ColoredBox(color: const Color(0xff060d20),
              child: Center(child: failed ? GestureDetector(
                onTap: () => setState(() { ready = false; failed = false; generation++; }),
                child: const Padding(padding: EdgeInsets.all(24),
                  child: Text('Kunne ikke åpne Akkar. Trykk for å prøve igjen.',
                    style: TextStyle(color: Color(0xffffffff),fontSize: 16))),
              ) : FutureBuilder<ByteData>(future: rootBundle.load('assets/akkar/icon-512-any.png'),
                builder: (context, data) => data.hasData ? Image.memory(data.data!.buffer.asUint8List(),width:144,height:144) : const SizedBox.shrink())),
            )
          ]),
        ))),
      ),
    ),
  );
}

