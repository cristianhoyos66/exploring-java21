package Java21;

import java.util.concurrent.CountDownLatch;

public class MillionVT {

  private static final int COUNT = 1_000_000;

  static void main(String[] args) {
    CountDownLatch countDownLatch = new CountDownLatch(COUNT);
    for (int i = 0; i < COUNT; i++) {
      Thread.startVirtualThread(
          () -> {
            try {
              Thread.sleep(1000);
              countDownLatch.countDown();
            } catch (InterruptedException e) {
              throw new RuntimeException(e);
            }
          });
    }
  }
}
