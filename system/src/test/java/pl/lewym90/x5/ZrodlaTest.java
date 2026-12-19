package pl.lewym90.x5;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.annotation.Config;

import java.lang.reflect.Method;

import static org.junit.Assert.assertEquals;

/** Kolejność sposobów włączania źródła: zapamiętany, potem pozostałe z 1–3, na końcu aplikacja producenta (4). */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 30)
public class ZrodlaTest {
    private static int nast(int k, int pierwszy) throws Exception {
        Method m = Zrodla.class.getDeclaredMethod("nastepny", int.class, int.class);
        m.setAccessible(true);
        return (Integer) m.invoke(null, k, pierwszy);
    }

    @Test public void kolejnosc() throws Exception {
        assertEquals(2, nast(1, 1)); assertEquals(3, nast(2, 1)); assertEquals(4, nast(3, 1));
        assertEquals(1, nast(2, 2)); assertEquals(3, nast(1, 2)); assertEquals(4, nast(3, 2));
        assertEquals(1, nast(3, 3)); assertEquals(2, nast(1, 3)); assertEquals(4, nast(2, 3));
    }
}
