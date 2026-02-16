package Java21;

public class VirtualThreadExample {

  static void main(String[] args) throws InterruptedException {

    // Normal thread
    var t = new Thread(() -> System.out.println("Starting Platform Thread"));

    t.start();
    t.join();

    // virtual thread
    var vt = Thread.startVirtualThread(() -> System.out.println("Starting Virtual Thread"));
    vt.join();
  }
}
