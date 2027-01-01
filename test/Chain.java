public class Chain {
    public static void main(String[] args) throws Throwable {
        Load.main(args);
        Dispatch.main(args);
        SystemsTest.main(args);
        GridTest.main(args);
        AnglesTest.main(args);
        Stress.main(args);
        System.out.println("Chain OK");
    }
}
