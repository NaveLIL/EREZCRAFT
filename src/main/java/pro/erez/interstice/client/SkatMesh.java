package pro.erez.interstice.client;

import net.minecraft.core.Direction;
import org.joml.Vector3d;
import org.joml.Vector3f;

/** Rejoin adjacent triangles emitted by the Skat exporter along Minecraft's quad diagonal. */
final class SkatMesh {
    static Vector3f normal(VehicleMeshData.Face face) {
        float[] vertices = face.vertices();
        return new Vector3f(vertices[3] - vertices[0], vertices[4] - vertices[1], vertices[5] - vertices[2])
                .cross(vertices[6] - vertices[0], vertices[7] - vertices[1], vertices[8] - vertices[2]).normalize();
    }

    static VehicleMeshData.Face join(VehicleMeshData.Face first, VehicleMeshData.Face second, Vector3f normal) {
        if (first.light() || second.light() || first.material().equals("glass") || !first.material().equals(second.material())) return null;
        // (a,b,c,c) and (a,c,d,d) become (a,b,c,d); preserve the original diagonal and winding.
        if (!sameVertex(first, 2, first, 3) || !sameVertex(second, 2, second, 3)
                || !sameVertex(first, 0, second, 0) || !sameVertex(first, 2, second, 1)) return null;
        Vector3f other = normal(second);
        if (!other.isFinite() || Direction.getNearest(normal.x, normal.y, normal.z) != Direction.getNearest(other.x, other.y, other.z)
                || normalByte(normal.x) != normalByte(other.x) || normalByte(normal.y) != normalByte(other.y)
                || normalByte(normal.z) != normalByte(other.z) || !sameSurface(first, second)) return null;

        float[] vertices = first.vertices().clone();
        float[] uv = first.uv().clone();
        System.arraycopy(second.vertices(), 6, vertices, 9, 3);
        System.arraycopy(second.uv(), 4, uv, 6, 2);
        return new VehicleMeshData.Face(first.material(), vertices, uv, false);
    }

    private static int normalByte(float value) {
        // QuadBakingVertexConsumer truncates each signed normalized component.
        return (int) (127 * value);
    }

    private static boolean sameVertex(VehicleMeshData.Face a, int ai, VehicleMeshData.Face b, int bi) {
        for (int axis = 0; axis < 3; axis++) {
            if (Float.floatToRawIntBits(a.vertices()[3 * ai + axis]) != Float.floatToRawIntBits(b.vertices()[3 * bi + axis])) return false;
        }
        for (int axis = 0; axis < 2; axis++) {
            if (Float.floatToRawIntBits(a.uv()[2 * ai + axis]) != Float.floatToRawIntBits(b.uv()[2 * bi + axis])) return false;
        }
        return true;
    }

    private static boolean sameSurface(VehicleMeshData.Face first, VehicleMeshData.Face second) {
        // Test coplanarity and a continuous affine UV map even if a renderer chooses the other diagonal.
        float[] a = first.vertices();
        float[] b = second.vertices();
        Vector3d u = offset(a, 3, a);
        Vector3d v = offset(a, 6, a);
        Vector3d d = offset(b, 6, a);
        double uu = u.dot(u), uv = u.dot(v), vv = v.dot(v);
        double den = uu * vv - uv * uv;
        if (den < 1e-20) return false;
        double du = d.dot(u), dv = d.dot(v);
        double s = (du * vv - dv * uv) / den;
        double t = (dv * uu - du * uv) / den;
        // The fourth vertex must be across AC from B in a convex quad.
        if (s >= 0 || t <= 0 || t >= 1 - s || d.fma(-s, u).fma(-t, v).lengthSquared() > 1e-14) return false;
        float[] uvA = first.uv();
        float[] uvB = second.uv();
        for (int axis = 0; axis < 2; axis++) {
            double mapped = uvA[axis] + s * (uvA[axis + 2] - uvA[axis]) + t * (uvA[axis + 4] - uvA[axis]);
            if (Math.abs(mapped - uvB[axis + 4]) > 1e-6) return false;
        }
        return true;
    }

    private static Vector3d offset(float[] point, int index, float[] origin) {
        return new Vector3d((double) point[index] - origin[0], (double) point[index + 1] - origin[1], (double) point[index + 2] - origin[2]);
    }

    private SkatMesh() {}
}
