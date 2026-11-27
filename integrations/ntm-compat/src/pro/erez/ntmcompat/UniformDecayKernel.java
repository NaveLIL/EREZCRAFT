package pro.erez.ntmcompat;

/** Same bulk-lane operations and masks as NTM beta14, without vector wrapper allocations. */
public final class UniformDecayKernel {
    private UniformDecayKernel() {}
    public static void decay(double[] values,int off,int n,double retention,double minBound,double fogRad,double destroyRad,long[] out){
        long changed=0,zeroed=0,fog=0,destroy=0;
        for(int i=0;i<n;i++){
            double prev=values[off+i],decayed=prev*retention;
            boolean zero=Double.isNaN(decayed)||(Math.abs(decayed)<1.0e-5D&&decayed>minBound);
            double next=zero?0.0D:Math.max(Math.min(decayed,Double.MAX_VALUE/2.0D),minBound);
            values[off+i]=next;
            if(next!=prev)changed|=1L<<i;
            if(next==0.0D)zeroed|=1L<<i;
            else {if(next>fogRad)fog|=1L<<i;if(next>=destroyRad)destroy|=1L<<i;}
        }
        out[0]=changed;out[1]=zeroed;out[2]=fog;out[3]=destroy;
    }
}
