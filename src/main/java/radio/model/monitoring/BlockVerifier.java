package radio.model.monitoring;

public class BlockVerifier {

    public static double bitErrorRate(int[] query, int[] reference) {
        if (query.length == 0 || query.length != reference.length) {
            throw new IllegalArgumentException(
                    "Fingerprint blocks must be nonempty and have the same length");
        }

        long differingBits = 0;
        for (int i = 0; i < query.length; i++) {
            differingBits += Integer.bitCount(query[i] ^ reference[i]);
        }

        return differingBits / (32.0 * query.length);
    }
}