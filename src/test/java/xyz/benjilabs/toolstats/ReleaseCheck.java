package xyz.benjilabs.toolstats;

public class ReleaseCheck {
    public static void main(String[] args) {
        String response = "{\"tag_name\":\"v1.10.0\",\"draft\":false,\"prerelease\":false}";
        assert UpdateChecker.release(response).equals("1.10.0");
        assert UpdateChecker.isNewer("1.10.0", "1.9.9");
        assert UpdateChecker.isNewer("1.3.1", "1.3.0");
        assert !UpdateChecker.isNewer("1.3.1", "1.3.1");
        assert !UpdateChecker.isNewer("1.4.2", "1.5.1");
        for (String bad : new String[]{response.replace("false","true"), response.replace("v1.10.0","1.10.0-rc1"),
                 response.replace("v1.10.0","not-a-tag")}) {
            try { UpdateChecker.release(bad); throw new AssertionError(bad); }
            catch (IllegalArgumentException expected) { }
        }
        System.out.println("Release checks passed");
    }
}
