import javax.tools.*;
import com.sun.source.util.JavacTask;
import java.io.*;
import java.nio.file.*;
import java.util.*;
public class ParseJava {
 public static void main(String[] args)throws Exception {
  JavaCompiler c=ToolProvider.getSystemJavaCompiler(); DiagnosticCollector<JavaFileObject> d=new DiagnosticCollector<>();
  try(StandardJavaFileManager fm=c.getStandardFileManager(d,null,null);var paths=Files.walk(Path.of(args[0]))) {
   List<File> files=paths.filter(p->p.toString().endsWith(".java")).map(Path::toFile).toList();
   JavacTask t=(JavacTask)c.getTask(null,fm,d,List.of("-proc:none"),null,fm.getJavaFileObjectsFromFiles(files));t.parse();
   for(var issue:d.getDiagnostics())if(issue.getKind()==Diagnostic.Kind.ERROR)throw new AssertionError(issue.toString());
   System.out.println("Parsed "+files.size()+" Java source files without syntax errors (not an Android compile).");
  }
 }
}
