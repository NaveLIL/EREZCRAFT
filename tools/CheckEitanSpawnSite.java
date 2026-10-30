import pro.erez.interstice.vehicle.EitanSpawnSite;
public class CheckEitanSpawnSite {
 public static void main(String[] a){int n=0;for(int x=-200;x<=200;x+=17)for(int z=-200;z<=200;z+=19)for(int y:new int[]{-30,64,170,250})for(double[] p:EitanSpawnSite.exits(x,y,z)){
  boolean overlap=p[0]+.3>x-2&&p[0]-.3<x+3&&p[2]+.3>z-5&&p[2]-.3<z+6;
  if(overlap||Math.abs(p[1]-y-.01)>1e-9)throw new AssertionError("Unsafe creator exit");n++;
 }System.out.println("EITAN_SPAWN_EXIT_PASS "+n);}
}
