const api=require('../../services/request')
const categories=['电气','给排水','网络','空调','家具','安防','其他'],codes=['ELECTRICAL','WATER','NETWORK','HVAC','FURNITURE','SECURITY','OTHER']
Page({data:{categories,categoryIndex:0,title:'',location:'',description:'',contactName:'',contactPhone:'',photos:[],submitting:false,organizations:[],organizationIndex:-1,organizationLoading:true},
  onLoad(){ this.loadOrganizations() },
  async loadOrganizations(){
    this.setData({organizationLoading:true})
    try {
      const organizations=await api.get('/portal/facility/repair-organizations')
      this.setData({organizations,organizationIndex:organizations.length===1?0:-1})
      if (!organizations.length) wx.showToast({title:'账号暂无有效报修机构',icon:'none'})
    } catch {
      this.setData({organizations:[],organizationIndex:-1})
    } finally {
      this.setData({organizationLoading:false})
    }
  },
  selectOrganization(e){this.setData({organizationIndex:Number(e.detail.value)})},
  input(e){this.setData({[e.currentTarget.dataset.key]:e.detail.value})},category(e){this.setData({categoryIndex:Number(e.detail.value)})},async choose(){const result=await wx.chooseMedia({count:6,mediaType:['image'],sourceType:['camera','album']});this.setData({photos:result.tempFiles.map(x=>x.tempFilePath)})},async submit(){const d=this.data;const organization=d.organizations[d.organizationIndex];if(!organization)return wx.showToast({title:'请先选择报修机构',icon:'none'});if(!d.title.trim()||!d.location.trim()||!d.description.trim()||!d.photos.length)return wx.showToast({title:'请完整填写并上传故障照片',icon:'none'});this.setData({submitting:true});try{const ids=[];for(const path of d.photos){const file=await api.upload('/files?businessType=WORKFLOW_FORM_DRAFT',path);ids.push(file.id)}await api.post('/portal/facility/repair-orders',{organizationId:organization.id,title:d.title,category:codes[d.categoryIndex],description:d.description,location:d.location,urgency:'NORMAL',contactName:d.contactName,contactPhone:d.contactPhone,dispatchMode:'AUTO',reportFileIds:ids});wx.showToast({title:'报修成功'});setTimeout(()=>wx.navigateBack(),600)}finally{this.setData({submitting:false})}}})
