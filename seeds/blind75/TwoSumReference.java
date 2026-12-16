import java.io.BufferedInputStream;
import java.util.Scanner;

/** Adapt MeetCode's n/target/values format to the DSA twoSum method. */
public class TwoSumReference {
    public static void main(String[] args) {
        try (var input = new Scanner(new BufferedInputStream(System.in))) {
            int size = input.nextInt();
            int target = input.nextInt();
            int[] values = new int[size];
            for (int index = 0; index < size; index++) {
                values[index] = input.nextInt();
            }
            if (input.hasNext()) {
                throw new IllegalArgumentException("Unconsumed input");
            }
            int[] result = problem1.twoSum(values, target);
            System.out.println(result[0] + " " + result[1]);
        }
    }
}
