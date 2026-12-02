package com.chronos.service.iService;

import com.chronos.model.dto.AdminUserDTO;
import com.chronos.model.vo.AdminUserVO;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import java.util.Set;

public interface IAdminUserService {
  Page<AdminUserVO> pageUsers(AdminUserDTO paramAdminUserDTO, Pageable paramPageable);
  Page<AdminUserVO> pageUsers(AdminUserDTO dto, Pageable pageable, Set<String> allowedOrganizationIds);
  
  AdminUserVO getUserById(String paramString);

  AdminUserVO getUserByEmployeeId(String employeeId);
  
  void save(AdminUserDTO paramAdminUserDTO);
  
  void update(AdminUserDTO paramAdminUserDTO);
  
  void delete(String paramString);
}
