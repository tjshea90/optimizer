package com.tj.optimized;

import org.junit.runner.*;
import org.junit.runner.notification.*;
import org.junit.runner.manipulation.Filter;
public class RunTests {
  public static void main(String[] a) throws Exception {
    int bad = 0, n = 0;
    for (String s : a) {
      String[] p = s.split("#");
      Class<?> c = Class.forName("com.tj.optimized." + p[0]);
      Request r = Request.aClass(c);
      if (p.length > 1) { final String m = p[1]; r = r.filterWith(new Filter() {
        public boolean shouldRun(Description d) { return d.isSuite() || d.getMethodName().startsWith(m); }
        public String describe() { return m; } }); }
      JUnitCore j = new JUnitCore();
      j.addListener(new RunListener() {
        long t; public void testStarted(Description d) { t = System.currentTimeMillis(); }
        public void testFailure(Failure f) { String[] l = f.getTrace().split("\n"); System.out.println("FAIL " + f.getDescription().getMethodName() + ": " + String.join("\n   ", java.util.Arrays.copyOf(l, Math.min(l.length, 6)))); }
        public void testFinished(Description d) { System.out.println("done " + d.getMethodName() + " " + (System.currentTimeMillis() - t) + " ms"); }
      });
      Result res = j.run(r); bad += res.getFailureCount(); n += res.getRunCount();
    }
    System.out.println(n + " tests, " + bad + " failed");
    System.exit(bad == 0 ? 0 : 1);
  }
}
