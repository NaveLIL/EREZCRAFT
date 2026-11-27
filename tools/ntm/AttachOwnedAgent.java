import com.sun.tools.attach.VirtualMachine;
public final class AttachOwnedAgent {
 public static void main(String[] args)throws Exception{var vm=VirtualMachine.attach(args[0]);try{vm.loadAgent(args[1]);}finally{vm.detach();}}
}
