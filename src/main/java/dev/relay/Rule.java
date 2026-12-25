package dev.relay;

import java.util.*;
import java.util.regex.*;
import net.minecraft.resources.ResourceLocation;
import net.minecraftforge.registries.ForgeRegistries;

final class Rule {
    static final Pattern WHEN=Pattern.compile("when\\s+(count|fill|fluid|tank|rpm|stress|redstone|present|output)\\s*\\(\\s*(\\d{1,2})\\s*(?:,\\s*[\"']?([a-z0-9_./:-]{1,128})[\"']?\\s*)?\\)\\s*(>=|<=|==|!=|>|<)\\s*(-?\\d{1,12}(?:\\.\\d{1,5})?)\\s+then\\s+(.+)");
    static final Pattern ACTION=Pattern.compile("(stop|run|on|off|signal|reverse|forward|pulse)\\s*\\(\\s*(\\d{1,2})\\s*(?:,\\s*(\\d{1,4})\\s*)?\\)");
    int source,target;
    String metric,filter,operator;
    double threshold;
    double reading;
    Action yes,no;
    boolean last,started;
    record Action(int target,int value,int duration){
        static Action parse(String text,Factory.Data d){
            var m=ACTION.matcher(text.strip());
            if(!m.matches())throw new IllegalArgumentException("Expected action(port)");
            int target=Integer.parseInt(m.group(2));
            if(!"relay:factory_output".equals(d.types.get(target)))throw new IllegalArgumentException("Port "+target+" needs a Factory Output");
            int arg=m.group(3)==null?-1:Integer.parseInt(m.group(3));
            String name=m.group(1);
            if(name.equals("signal")){
                if(arg<0||arg>15)throw new IllegalArgumentException("Signal must be 0 to 15");
                return new Action(target,arg,0);
            }
            if(name.equals("pulse")){
                if(arg<1||arg>1200)throw new IllegalArgumentException("Pulse must be 1 to 1200 ticks");
                return new Action(target,0,arg);
            }
            if(arg!=-1)throw new IllegalArgumentException("Unexpected second argument");
            return new Action(target,Set.of("stop","on","reverse").contains(name)?15:0,0);
        }
    }
    static List<Rule> parse(Factory.Data d){
        List<Rule> all=new ArrayList<>();
        int line=0;
        for(String raw:d.text.split("\n")){
            line++;
            String text=raw.strip();
            if(text.isEmpty()||text.startsWith("#"))continue;
            if(all.size()>=32||text.length()>320)throw new IllegalArgumentException("Limit 32 rules, 320 characters each");
            try{
                Rule r=new Rule();
                boolean watch=text.startsWith("watch ");
                var m=WHEN.matcher(watch?"when "+text.substring(6)+" then display":text);
                if(!m.matches())throw new IllegalArgumentException("Expected when sensor(port) > value then action(port)");
                r.source=Integer.parseInt(m.group(2));r.metric=m.group(1);
                if(!d.links.containsKey(r.source))throw new IllegalArgumentException("Link input "+r.source+" first");
                r.filter=m.group(3)==null?"":m.group(3);
                if(!r.filter.isEmpty()){
                    var id=ResourceLocation.tryParse(r.filter);
                    if(!Set.of("count","fluid","present").contains(r.metric)||id==null||!(r.metric.equals("fluid")?ForgeRegistries.FLUIDS.containsKey(id):ForgeRegistries.ITEMS.containsKey(id)))throw new IllegalArgumentException("Invalid filter "+r.filter);
                    r.filter=id.toString();
                }
                r.operator=m.group(4);r.threshold=Double.parseDouble(m.group(5));
                if(watch){
                    if(!m.group(6).equals("display"))throw new IllegalArgumentException("A watch has no action");
                    all.add(r);continue;
                }
                String[] parts=m.group(6).split("\\s+else\\s+",2);
                r.yes=Action.parse(parts[0],d);r.target=r.yes.target;
                if(parts.length==2){
                    r.no=Action.parse(parts[1],d);
                    if(r.no.target!=r.target)throw new IllegalArgumentException("Use same output in both branches");
                }
                all.add(r);
            }catch(IllegalArgumentException ex){throw new IllegalArgumentException("Line "+line+"  "+ex.getMessage());}
        }
        if(all.isEmpty())throw new IllegalArgumentException("Enter a rule first");
        return all;
    }
    void execute(Sample sample,Factory.Data d,long now){
        double n=sample.value(metric,filter);
        reading=n;
        boolean result=switch(operator){
            case ">"->n>threshold;case "<"->n<threshold;case ">="->n>=threshold;case "<="->n<=threshold;case "=="->n==threshold;default->n!=threshold;
        };
        Action a=result?yes:no;
        if(a!=null){
            if(a.duration>0){
                if(!started||result!=last)d.pulses.put(target,now+a.duration);
            }else d.levels.put(target,a.value);
        }
        started=true;last=result;
    }
}
