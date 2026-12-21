// Root-only helper: register + enable a fabricated overlay with ANY Res_value type (e.g. dimen),
// bypassing FabricatedOverlay's [16,31] type check. Run via:
//   su -c "CLASSPATH=/data/local/tmp/fab.dex app_process / Fab <name> <targetPkg> <pkg:type/name> <type> <data>"
// type/data are hex or decimal; 17dp dimen = type 0x05 data 0x1101.
import java.lang.reflect.*;
import java.util.List;
public class Fab {
    static int num(String s){ return s.startsWith("0x") ? (int)Long.parseLong(s.substring(2),16) : Integer.parseInt(s); }
    static Field field(Class<?> c, String n) throws Exception { Field f=c.getDeclaredField(n); f.setAccessible(true); return f; }
    public static void main(String[] a) throws Exception {
        String name=a[0], target=a[1], res=a[2]; int type=num(a[3]), data=num(a[4]);
        Class<?> foB=Class.forName("android.content.om.FabricatedOverlay$Builder");
        Object b=foB.getConstructor(String.class,String.class,String.class).newInstance("com.android.shell",name,target);
        foB.getMethod("setResourceValue",String.class,int.class,int.class,String.class).invoke(b,res,0x10,data,null);
        Object fo=foB.getMethod("build").invoke(b);
        Object internal=field(fo.getClass(),"mOverlay").get(fo);
        List<?> entries=(List<?>)field(internal.getClass(),"entries").get(internal);
        for(Object e:entries) field(e.getClass(),"dataType").setInt(e,type);
        Class<?> txB=Class.forName("android.content.om.OverlayManagerTransaction$Builder");
        Object tb=txB.getConstructor().newInstance();
        txB.getMethod("registerFabricatedOverlay",fo.getClass()).invoke(tb,fo);
        Object id=fo.getClass().getMethod("getIdentifier").invoke(fo);
        txB.getMethod("setEnabled",id.getClass(),boolean.class,int.class).invoke(tb,id,true,0);
        Object tx=txB.getMethod("build").invoke(tb);
        Object binder=Class.forName("android.os.ServiceManager").getMethod("getService",String.class).invoke(null,"overlay");
        Object om=Class.forName("android.content.om.IOverlayManager$Stub").getMethod("asInterface",Class.forName("android.os.IBinder")).invoke(null,binder);
        om.getClass().getMethod("commit",tx.getClass()).invoke(om,tx);
        System.out.println("ok "+id);
    }
}
