package app.lingxi

// Keep a halo of cells for filtered edges. Cells deform with UV, so a transparent
// cell stays transparent at every point in the swimming animation.
internal fun meshIndices(pixels:IntArray,width:Int,height:Int,n:Int=96):ShortArray{
    val cells=BooleanArray(n*n)
    for(y in 0 until height){
        val row=y*n/height*n
        for(x in 0 until width){
            if(pixels[y*width+x] ushr 24!=0)cells[row+x*n/width]=true
        }
    }
    val keep=BooleanArray(n*n)
    for(i in cells.indices)if(cells[i]){
        val x=i%n;val y=i/n
        for(j in maxOf(0,y-1)..minOf(n-1,y+1))for(k in maxOf(0,x-1)..minOf(n-1,x+1))keep[j*n+k]=true
    }
    val result=ShortArray(keep.count{it}*6)
    var p=0
    for(i in keep.indices)if(keep[i]){
        val a=i+i/n
        result[p++]=a.toShort();result[p++]=(a+1).toShort();result[p++]=(a+n+1).toShort()
        result[p++]=(a+1).toShort();result[p++]=(a+n+2).toShort();result[p++]=(a+n+1).toShort()
    }
    return result
}
