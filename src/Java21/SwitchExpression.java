package Java21;

public class SwitchExpression {
  static void main(String[] args) {
    System.out.println(getNumberOfRooms(2000000));
  }

  public static int getNumberOfRooms(int budget) {
    return switch (budget) {
      case 1000000 -> 1;
      case 2000000 -> 2;
      case 4000000 -> 3;
      default -> throw new IllegalStateException("No rooms for this budget");
    };
  }
}
