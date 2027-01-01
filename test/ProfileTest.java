import parallelsector.Metrics;
public class ProfileTest {
    public static void main(String[] args) throws Exception {
        var s=new ProfileTest();
        for(int i=0;i<121;i++) {
            Metrics.frame(s);
            Metrics.begin(1);
            Metrics.scriptBegin(s,1f);
            Thread.sleep(1);
            Metrics.scriptEnd();
            Metrics.end(1);
        }
    }
}
